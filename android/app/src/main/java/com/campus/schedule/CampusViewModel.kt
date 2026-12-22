package com.campus.schedule

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.campus.schedule.core.AppData
import com.campus.schedule.core.AppReleaseInfo
import com.campus.schedule.core.AppUpdater
import com.campus.schedule.core.CampusBackup
import com.campus.schedule.core.CampusDate
import com.campus.schedule.core.CampusExtras
import com.campus.schedule.core.CampusExtrasStore
import com.campus.schedule.core.CampusImporters
import com.campus.schedule.core.CampusStore
import com.campus.schedule.core.CampusWeather
import com.campus.schedule.core.CampusWeatherInfo
import com.campus.schedule.core.CourseBean
import com.campus.schedule.core.CourseEdit
import com.campus.schedule.core.GradeRecord
import com.campus.schedule.core.ImportFormat
import com.campus.schedule.core.ImportedScheduleCourses
import com.campus.schedule.core.LeaveRecord
import com.campus.schedule.core.ParsedDormPower
import com.campus.schedule.core.RepairRecord
import com.campus.schedule.core.StudyTask
import com.campus.schedule.core.TableCompat
import com.campus.schedule.core.TimeDetail
import com.campus.schedule.core.TimeUtils
import com.campus.schedule.portal.CampusAutoFetcher
import com.campus.schedule.portal.DormBindingIds
import com.campus.schedule.widget.CampusWidgetUpdater
import com.campus.schedule.core.ScheduleReview
import com.campus.schedule.core.SemesterDecision
import com.campus.schedule.core.SemesterRules
import com.campus.schedule.core.SemesterSwitch
import com.campus.schedule.core.SafeJson
import com.campus.schedule.core.UpdateCheckResult
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.atomic.AtomicBoolean

data class AppUpdateState(
    val checking: Boolean = false,
    val available: AppReleaseInfo? = null,
    val showDialog: Boolean = false,
    val isManualDialog: Boolean = false,
    val autoRemindMuted: Boolean = false,
    val downloading: Boolean = false,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val readyApkPath: String? = null,
    val error: String? = null,
)

data class CampusUiState(
    val data: AppData,
    val extras: CampusExtras,
    val activeTableId: Int,
    val currentWeek: Int,
    val selectedWeek: Int,
    val today: CampusDate,
    val weather: CampusWeatherInfo? = null,
    val lastSyncLabel: String? = null,
    val isAutoFetching: Boolean = false,
    val autoFetchStatus: String? = null,
    val needsPortalLogin: Boolean = false,
    val review: ScheduleReview? = null,
    val semesterSwitch: SemesterSwitch? = null,
    val fresh: Set<String> = emptySet(),
    val update: AppUpdateState = AppUpdateState(),
    val toastMessage: String? = null,
) {
    val activeTable: TableCompat
        get() = CampusStore.activeTable(data, activeTableId)

    val timeDetails: List<TimeDetail>
        get() = CampusStore.effectiveTimeDetails(data, activeTable.id)

    val weekCourses: List<CourseBean>
        get() = coursesForWeek(selectedWeek)

    fun coursesForWeek(week: Int): List<CourseBean> =
        CampusStore.coursesForWeek(data, activeTable.id, week)

    val todayCourses: List<CourseBean>
        get() = CampusStore.coursesForDay(data, activeTable.id, today.weekday(), currentWeek)

    val tomorrowCourses: List<CourseBean>
        get() {
            val tm = today.addDays(1)
            val tmWeek = TimeUtils.weekOf(activeTable.startDate, tm)
            return CampusStore.coursesForDay(data, activeTable.id, tm.weekday(), tmWeek)
        }

    val allCourses: List<CourseBean>
        get() = CampusStore.listCourses(data, activeTable.id)
            .sortedWith(compareBy<CourseBean> { it.day }.thenBy { it.startNode }.thenBy { it.startWeek })
}

class CampusViewModel(application: Application) : AndroidViewModel(application) {

    val inspection = androidx.compose.runtime.mutableStateOf<CourseBean?>(null)
    val editor = androidx.compose.runtime.mutableStateOf<CourseBean?>(null)
    var portalState: android.os.Bundle? = null
    val portal = androidx.compose.runtime.mutableStateOf<com.campus.schedule.portal.PortalService?>(null)
    private val dataFile = File(application.filesDir, "campus_data.json")
    private val extrasFile = File(application.filesDir, "campus_extras.json")
    private val prefs = application.getSharedPreferences("campus_portal_prefs", Context.MODE_PRIVATE)
    private val updatePrefs = application.getSharedPreferences("campus_update_prefs", Context.MODE_PRIVATE)
    @Volatile private var generation = 0
    private var syncJob: Job? = null
    private var updateCheckJob: Job? = null
    private var updateDownloadJob: Job? = null
    private val fetchRunning = AtomicBoolean(false)
    private var lastWeatherMs = -1800000L
    private var lastAutoFetchEpochMs: Long = -300000L
    private var pendingLegacyLink: Boolean
    private val _state: MutableStateFlow<CampusUiState>
    val state: StateFlow<CampusUiState>

    init {
        val extras = CampusExtrasStore.load(extrasFile)
        val stored = CampusStore.loadOrInit(dataFile)
        val loaded = SemesterRules.identifyLegacy(stored, extras.account)
        pendingLegacyLink = stored !== loaded
        if (!dataFile.exists()) runCatching { CampusStore.save(dataFile, loaded) }
        val table = CampusStore.activeTable(loaded)
        val today = CampusDate.today()
        val curWeek = TimeUtils.weekOf(table.startDate, today)
        val displayWeek = curWeek.coerceIn(1, table.maxWeek.coerceAtLeast(1))
        _state = MutableStateFlow(
            CampusUiState(
                data = loaded,
                extras = extras,
                activeTableId = table.id,
                currentWeek = curWeek,
                selectedWeek = displayWeek,
                today = today,
                lastSyncLabel = prefs.getString("last_sync_label", null),
                update = AppUpdateState(
                    autoRemindMuted = updatePrefs.getBoolean("auto_remind_muted", false),
                ),
            )
        )
        state = _state.asStateFlow()

        // 异步拉取南宁实时天气（离线静默忽略，不阻塞启动）
        if (!extras.autoSyncOnLaunch) viewModelScope.launch {
            val info = CampusWeather.fetchNanningWeather()
            if (info != null) {
                _state.value = _state.value.copy(weather = info)
            }
        }
        // 启动时按 12 小时节流静默检查 GitHub 最新版本（失败不打扰）
        checkAppUpdate(manual = false)
    }

    /** 检查 GitHub 最新正式版本；自动检查按 12 小时节流且尊重「不再提醒」，手动检查立即触发。 */
    fun checkAppUpdate(manual: Boolean) {
        val curUpdate = _state.value.update
        if (curUpdate.checking || curUpdate.downloading) return
        val nowMs = System.currentTimeMillis()
        if (!manual) {
            if (updatePrefs.getBoolean("auto_remind_muted", false)) return
            val lastCheck = updatePrefs.getLong("last_check_ms", 0L)
            if (nowMs - lastCheck < 12L * 3600_000L) return
        }
        updateCheckJob?.cancel()
        updateCheckJob = viewModelScope.launch {
            _state.update { it.copy(update = it.update.copy(checking = true, error = null)) }
            when (val res = AppUpdater.checkLatestRelease(BuildConfig.VERSION_NAME)) {
                is UpdateCheckResult.UpdateAvailable -> {
                    val release = res.release
                    updatePrefs.edit().putLong("last_check_ms", System.currentTimeMillis()).apply()
                    val muted = updatePrefs.getBoolean("auto_remind_muted", false)
                    val todayKey = "${release.tagName}/${CampusDate.today().format()}"
                    val deferredToday = updatePrefs.getString("deferred_tag_day", null) == todayKey
                    val shouldPopup = manual || (!muted && !deferredToday)
                    _state.update { st ->
                        val sameRelease = st.update.available?.tagName == release.tagName
                        st.copy(
                            update = st.update.copy(
                                checking = false,
                                available = release,
                                showDialog = shouldPopup,
                                isManualDialog = manual,
                                autoRemindMuted = muted,
                                readyApkPath = if (sameRelease) st.update.readyApkPath else null,
                                error = null,
                            )
                        )
                    }
                }
                is UpdateCheckResult.UpToDate -> {
                    updatePrefs.edit().putLong("last_check_ms", System.currentTimeMillis()).apply()
                    val muted = updatePrefs.getBoolean("auto_remind_muted", false)
                    _state.update { st ->
                        st.copy(
                            update = AppUpdateState(autoRemindMuted = muted),
                            toastMessage = if (manual) "已是最新版本（v${BuildConfig.VERSION_NAME}）" else st.toastMessage,
                        )
                    }
                }
                is UpdateCheckResult.Failed -> {
                    _state.update { st ->
                        st.copy(
                            update = st.update.copy(checking = false),
                            toastMessage = if (manual) res.message else st.toastMessage,
                        )
                    }
                }
            }
        }
    }

    fun openUpdateDialog() {
        if (_state.value.update.available != null) {
            _state.update { it.copy(update = it.update.copy(showDialog = true, isManualDialog = true, error = null)) }
        }
    }

    fun dismissUpdateDialog(neverRemind: Boolean = false) {
        updateDownloadJob?.cancel()
        val rel = _state.value.update.available
        val editor = updatePrefs.edit()
        if (neverRemind) {
            editor.putBoolean("auto_remind_muted", true)
        } else if (rel != null) {
            editor.putString("deferred_tag_day", "${rel.tagName}/${CampusDate.today().format()}")
        }
        editor.apply()
        _state.update { st ->
            st.copy(
                update = st.update.copy(
                    showDialog = false,
                    downloading = false,
                    autoRemindMuted = if (neverRemind) true else st.update.autoRemindMuted,
                    error = null,
                ),
                toastMessage = if (neverRemind) "已关闭自动更新提醒，随时可在设置中手动检查" else st.toastMessage,
            )
        }
    }

    fun restoreAutoUpdateReminders() {
        updatePrefs.edit().putBoolean("auto_remind_muted", false).remove("deferred_tag_day").apply()
        _state.update { st ->
            st.copy(
                update = st.update.copy(autoRemindMuted = false),
                toastMessage = "已恢复新版本自动提醒",
            )
        }
    }

    fun cancelUpdateDownload() {
        updateDownloadJob?.cancel()
        _state.update { st ->
            st.copy(update = st.update.copy(downloading = false, error = null))
        }
    }

    fun startUpdateDownload(onReadyToInstall: (File) -> Unit) {
        val rel = _state.value.update.available ?: return
        if (_state.value.update.downloading) return
        updateDownloadJob?.cancel()
        updateDownloadJob = viewModelScope.launch {
            _state.update { st ->
                st.copy(
                    update = st.update.copy(
                        downloading = true,
                        downloadedBytes = 0L,
                        totalBytes = rel.apkSizeBytes,
                        error = null,
                    )
                )
            }
            val result = AppUpdater.downloadApk(
                context = getApplication(),
                release = rel,
                currentVersion = BuildConfig.VERSION_NAME,
                onProgress = { downloaded, total ->
                    _state.update { st ->
                        st.copy(
                            update = st.update.copy(
                                downloadedBytes = downloaded,
                                totalBytes = total,
                            )
                        )
                    }
                },
            )
            result.onSuccess { apkFile ->
                _state.update { st ->
                    st.copy(
                        update = st.update.copy(
                            downloading = false,
                            downloadedBytes = apkFile.length(),
                            totalBytes = apkFile.length(),
                            readyApkPath = apkFile.absolutePath,
                            error = null,
                        )
                    )
                }
                onReadyToInstall(apkFile)
            }.onFailure { err ->
                _state.update { st ->
                    st.copy(
                        update = st.update.copy(
                            downloading = false,
                            error = err.message ?: "下载失败，请稍后重试或用浏览器下载",
                        )
                    )
                }
            }
        }
    }

    private fun nowStamp(): String =
        LocalDateTime.now().format(DateTimeFormatter.ofPattern("MM-dd HH:mm"))

    private fun persist(
        newData: AppData = _state.value.data,
        newExtras: CampusExtras = _state.value.extras,
        activeTableId: Int = _state.value.activeTableId,
        selectedWeek: Int? = null,
        lastSyncLabel: String? = _state.value.lastSyncLabel,
        needsPortalLogin: Boolean = _state.value.needsPortalLogin,
        message: String? = null,
        refreshWidgets: Boolean = true,
    ) {
        try {
            if (newData !== _state.value.data || pendingLegacyLink && newExtras.account != _state.value.extras.account) {
                CampusStore.save(dataFile, newData)
                pendingLegacyLink = false
            }
            if (newExtras !== _state.value.extras) {
                CampusExtrasStore.save(extrasFile, newExtras)
                if (newExtras.account != _state.value.extras.account) SafeJson.clearHistory(extrasFile)
            }
        } catch (_: Exception) {
            _state.update { it.copy(toastMessage = "保存失败，请检查剩余空间后重试") }
            return
        }
        val table = CampusStore.activeTable(newData, activeTableId)
        val today = CampusDate.today()
        val curWeek = TimeUtils.weekOf(table.startDate, today)
        val targetWeek = (selectedWeek ?: _state.value.selectedWeek)
            .coerceIn(1, table.maxWeek.coerceAtLeast(1))
        _state.value = _state.value.copy(
            semesterSwitch = _state.value.semesterSwitch?.takeIf { it.original === newData && newExtras.account == _state.value.extras.account },
            review = _state.value.review?.takeIf { it.original === newData },
            data = newData,
            extras = newExtras,
            activeTableId = table.id,
            currentWeek = curWeek,
            selectedWeek = targetWeek,
            today = today,
            lastSyncLabel = lastSyncLabel,
            needsPortalLogin = needsPortalLogin,
            toastMessage = message,
        )
        if (refreshWidgets) {
            CampusWidgetUpdater.refreshAll(getApplication())
        }
    }

    /** 若切回前台距离上次刷新已超过 5 分钟，自动在后台静默刷新全部校园数据。 */
    fun triggerAutoFetchIfStale(minIntervalMs: Long = 5 * 60_000L) {
        if (!_state.value.extras.autoSyncOnLaunch) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastAutoFetchEpochMs >= minIntervalMs) {
            triggerAutoFetch(isManual = false)
        }
    }

    /**
     * 一键实时抓取 / 打开软件自动静默刷新：
     * 同步刷新 南宁天气 + 宿舍电量 + 整学期课表 + 全部成绩 + 请假与网络报修进度。
     */
    fun triggerAutoFetch(isManual: Boolean) {
        if (_state.value.semesterSwitch != null || !fetchRunning.compareAndSet(false, true)) return
        lastAutoFetchEpochMs = android.os.SystemClock.elapsedRealtime()
        val epoch = generation
        syncJob = viewModelScope.launch {
            _state.value = _state.value.copy(
                fresh = emptySet(),
                isAutoFetching = true,
                autoFetchStatus = if (isManual) "正在连接校园服务..." else "后台自动刷新中...",
            )
            try {
                val weatherDeferred = async {
                    if (isManual || android.os.SystemClock.elapsedRealtime() - lastWeatherMs >= 1800000L || _state.value.weather == null)
                        CampusWeather.fetchNanningWeather()?.also { lastWeatherMs = android.os.SystemClock.elapsedRealtime() }
                    else null
                }
                val stBefore = _state.value
                val exBefore = stBefore.extras
                val batch = CampusAutoFetcher.fetchAll(
                    context = getApplication(),
                    tableId = stBefore.activeTable.id,
                    extras = exBefore,
                    onProgress = { status ->
                        _state.update { if (generation == epoch) it.copy(autoFetchStatus = status) else it }
                    },
                )
                val weatherInfo = weatherDeferred.await()
                if (generation != epoch) return@launch

                val stamp = nowStamp()
                val today = CampusDate.today()
                val dateLabel = String.format("%02d-%02d", today.m, today.d)

                val decision = batch.schedule?.let {
                    SemesterSwitch.detect(stBefore.data, it, batch.semesterUsed, batch.account,
                        exBefore.account.isNotBlank() && exBefore.account != batch.account)
                }
                val comparison = batch.schedule?.takeIf { decision == SemesterDecision.Same }?.let { schedule ->
                    withContext(Dispatchers.Default) { ScheduleReview.compare(stBefore.data, schedule, batch.semesterUsed) }
                }
                if (generation != epoch) return@launch
                val current = _state.value
                var extra = current.extras.forAccount(batch.account)
                val switched = extra.account != current.extras.account && extra != current.extras.copy(account = extra.account)
                if (switched) prefs.edit().clear().apply()
                val fresh = mutableSetOf<String>()
                if (weatherInfo != null) fresh += "天气"
                if (!switched && exBefore.dormRoomId == extra.dormRoomId && exBefore.dormApartId == extra.dormApartId) {
                    batch.power?.let { p ->
                        extra = CampusExtrasStore.recordPower(extra, dateLabel, p.remaining, p.unit,
                            p.roomCode.ifBlank { extra.dormRoom }, stamp, used = p.used, meterTime = p.meterTime)
                        fresh += "电量"
                    }
                }
                var review = if (switched) null else current.review
                var offer = if (switched) null else current.semesterSwitch
                if (current.data === stBefore.data && current.activeTable.id == stBefore.activeTable.id) {
                    if (decision is SemesterSwitch) {
                        review = null
                        offer = decision.takeIf { shouldOffer(it, isManual) }
                    } else if (decision == SemesterDecision.Skip) review = null
                    comparison?.let { diff ->
                        val identical = !diff.dateChanged && diff.additions.isEmpty() && diff.conflicts == 0 && diff.localOnly == 0
                        val acknowledged = prefs.getString("reviewed", null) == diff.signature
                        review = if (identical || acknowledged && !isManual) null else diff
                        if (review == null) fresh += "课表"
                    }
                }
                if (batch.gradesChecked) {
                    extra = extra.copy(grades = batch.grades, lastGradesSyncAt = stamp)
                    fresh += "成绩"
                }
                if (batch.workflowChecked) {
                    extra = extra.copy(leaves = batch.leaves, repairs = batch.repairs,
                        lastLeaveSyncAt = stamp, lastRepairSyncAt = stamp)
                    fresh += setOf("请假", "报修")
                }
                if (batch.countsChecked) extra = extra.copy(pendingWorkflowCount = batch.pendingWorkflowCount,
                    unreadNoticeCount = batch.unreadNoticeCount)
                if (fresh.size == 6) extra = extra.copy(lastFullSyncAt = stamp)
                val label = when {
                    "课表" in fresh -> stamp
                    switched -> null
                    else -> current.lastSyncLabel
                }
                val msg = when {
                    batch.unavailable -> "校园服务暂时不可用，请检查网络后重试"
                    batch.needsPortalLogin -> "请先登录校园账号"
                    offer != null -> null
                    decision == SemesterDecision.Skip -> "学校返回的学期与当前课表不符，已保留本地课表"
                    review != null -> "课表有变化，请核对后再合并"
                    else -> "本次成功更新 " + fresh.size + " 项，其余保留上次结果"
                }
                persist(newExtras = extra, lastSyncLabel = label, needsPortalLogin = batch.needsPortalLogin,
                    message = if (isManual) msg else null, refreshWidgets = false)
                if (_state.value.extras == extra) {
                    prefs.edit().putString("last_sync_label", label).apply()
                    _state.update { it.copy(fresh = fresh, review = review, semesterSwitch = offer, weather = weatherInfo ?: it.weather) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.update { it.copy(toastMessage = "同步中断，保留本地数据") }
            } finally {
                if (generation == epoch) {
                    _state.update { it.copy(isAutoFetching = false, autoFetchStatus = null) }
                    fetchRunning.set(false)
                }
            }
        }
    }

    private fun shouldOffer(plan: SemesterSwitch, manual: Boolean) =
        plan.shouldOffer(manual, prefs.getString("deferred_term", null), CampusDate.today().format())

    // true 表示已处理，网页不能再对原课表弹出覆盖/追加选项。
    fun routePortalSchedule(schedule: ImportedScheduleCourses, code: String, account: String, manual: Boolean): Boolean {
        val st = _state.value
        if (!manual && !st.extras.autoSyncOnLaunch) return false
        if (account.isNotBlank() && st.extras.account != account) {
            if (manual) _state.update { it.copy(toastMessage = "账号已变化，请重新同步") }
            return true
        }
        val id = account.ifBlank { st.extras.account }
        // 无法识别账号或学期的网页保留原有的手动导入确认。
        if (code.isBlank() || id.isBlank()) return false
        return when (val decision = SemesterSwitch.detect(st.data, schedule, code, id)) {
            SemesterDecision.Same -> false
            SemesterDecision.Skip -> {
                if (manual) _state.update { it.copy(toastMessage = "学校返回的学期与当前课表不符，已保留本地课表") }
                true
            }
            is SemesterSwitch -> {
                if (shouldOffer(decision, manual)) {
                    stopPortalSync()
                    _state.update { it.copy(semesterSwitch = decision) }
                }
                true
            }
        }
    }

    fun deferSemester(plan: SemesterSwitch) {
        if (_state.value.semesterSwitch !== plan) return
        prefs.edit().putString("deferred_term", plan.deferKey + "/" + CampusDate.today().format()).apply()
        _state.update { it.copy(semesterSwitch = null) }
    }

    fun acceptSemester(plan: SemesterSwitch, start: String): Boolean {
        val st = _state.value
        if (st.semesterSwitch !== plan || st.data !== plan.original ||
            SemesterRules.owner(st.extras.account) != plan.owner) return false
        if (plan.target == null && SemesterRules.firstMonday(plan.code, start) == null) return false
        val updated = plan.apply(start)
        val table = CampusStore.activeTable(updated)
        val label = if (plan.target == null) nowStamp() else null
        persist(newData = updated, activeTableId = table.id, lastSyncLabel = label,
            selectedWeek = TimeUtils.weekOf(table.startDate, CampusDate.today()),
            message = "已切换到 " + table.tableName + "，原课表已保留")
        if (_state.value.data !== updated) return false
        prefs.edit().remove("reviewed").remove("deferred_term").putString("last_sync_label", label).apply()
        _state.update { it.copy(review = null, semesterSwitch = null,
            fresh = if (plan.target == null) it.fresh + "课表" else it.fresh - "课表") }
        return true
    }

    fun resolveReview(diff: ScheduleReview, merge: Boolean, start: String? = null) {
        if (_state.value.review !== diff || _state.value.data !== diff.original) return
        if (merge && (start == null || CampusDate.parse(start) == null)) return
        val result = if (merge) SemesterRules.bind(diff.merge(start), diff.semester, _state.value.extras.account) else diff.original
        val label = nowStamp()
        persist(newData = result, lastSyncLabel = label, refreshWidgets = merge,
            selectedWeek = if (merge) TimeUtils.weekOf(CampusStore.activeTable(result).startDate, CampusDate.today()) else null,
            message = when {
                !merge -> "已保留本地课表"
                diff.additions.isEmpty() -> "已校正第一周，课程保持不变"
                else -> "已同步开学日并补充无冲突课程"
            })
        if (_state.value.data !== result) return
        prefs.edit().putString("reviewed", diff.signature).putString("last_sync_label", label).apply()
        _state.update { it.copy(review = null, fresh = it.fresh + "课表") }
    }

    fun selectTable(id: Int?) {
        val st = _state.value
        if (id == st.activeTable.id) return
        stopPortalSync()
        val updated = if (id == null) CampusStore.newTable(st.data) else st.data.copy(selectedTable = id)
        val table = CampusStore.activeTable(updated)
        prefs.edit().remove("last_sync_label").remove("reviewed").apply()
        persist(newData = updated, activeTableId = table.id, lastSyncLabel = null,
            selectedWeek = TimeUtils.weekOf(table.startDate, CampusDate.today()), message = "已切换到 " + table.tableName)
    }

    fun undoSchedule() {
        val previous = File(dataFile.path + ".previous")
        if (!previous.isFile) {
            _state.update { it.copy(toastMessage = "没有可恢复的上一个版本") }
            return
        }
        val restored = CampusStore.readValid(previous) ?: return
        persist(newData = restored, activeTableId = CampusStore.activeTable(restored).id,
            lastSyncLabel = null, message = "已恢复上一次保存的课表")
        prefs.edit().remove("last_sync_label").remove("reviewed").apply()
    }

    fun stopPortalSync() {
        generation++
        syncJob?.cancel()
        fetchRunning.set(false)
        _state.update { it.copy(isAutoFetching = false, autoFetchStatus = null, review = null, semesterSwitch = null, fresh = emptySet()) }
    }

    fun clearPortal() {
        portalState = null
        stopPortalSync()
        prefs.edit().clear().apply()
        persist(newExtras = _state.value.extras.withoutPortal(), needsPortalLogin = true,
            lastSyncLabel = null, refreshWidgets = false, message = "已清除校园缓存，保留本地课表和待办")
        runCatching { SafeJson.clearHistory(extrasFile) }
    }

    fun verifyAccount(id: String) {
        if (id.isBlank() || id == _state.value.extras.account) return
        stopPortalSync()
        prefs.edit().clear().apply()
        persist(newExtras = _state.value.extras.forAccount(id), lastSyncLabel = null, refreshWidgets = false)
    }

    fun refreshDate(today: CampusDate = CampusDate.today()) {
        _state.update { st ->
            if (st.today == today) st else {
                val week = TimeUtils.weekOf(st.activeTable.startDate, today)
                val max = st.activeTable.maxWeek.coerceIn(1,30)
                st.copy(today = today, currentWeek = week,
                    selectedWeek = if (st.selectedWeek == st.currentWeek.coerceIn(1,max)) week.coerceIn(1,max) else st.selectedWeek)
            }
        }
    }

    fun setAutoSyncOnLaunch(enabled: Boolean) {
        persist(
            newExtras = _state.value.extras.copy(autoSyncOnLaunch = enabled),
            message = if (enabled) "已开启：打开软件自动实时刷新" else "已关闭启动自动刷新",
            refreshWidgets = false,
        )
    }

    fun selectWeek(week: Int) {
        val maxW = _state.value.activeTable.maxWeek.coerceAtLeast(1)
        val clamped = week.coerceIn(1, maxW)
        if (clamped != _state.value.selectedWeek) {
            _state.value = _state.value.copy(selectedWeek = clamped)
        }
    }

    fun jumpToCurrentWeek() {
        val st = _state.value
        val maxW = st.activeTable.maxWeek.coerceAtLeast(1)
        _state.value = st.copy(selectedWeek = st.currentWeek.coerceIn(1, maxW))
    }

    fun selectTheme(themeId: String) {
        persist(
            newExtras = _state.value.extras.copy(themeId = themeId),
            refreshWidgets = false,
        )
    }

    fun addStudyTask(title: String, courseName: String, dueDate: String) {
        val t = StudyTask(
            id = System.currentTimeMillis(),
            title = title,
            courseName = courseName,
            dueDate = dueDate,
            done = false,
        )
        val updated = _state.value.extras.copy(tasks = listOf(t) + _state.value.extras.tasks)
        persist(newExtras = updated, message = "已记下待办", refreshWidgets = false)
    }

    fun toggleStudyTask(taskId: Long) {
        val updated = _state.value.extras.copy(
            tasks = _state.value.extras.tasks.map { if (it.id == taskId) it.copy(done = !it.done) else it }
        )
        persist(newExtras = updated, refreshWidgets = false)
    }

    fun deleteStudyTask(taskId: Long) {
        val updated = _state.value.extras.copy(
            tasks = _state.value.extras.tasks.filterNot { it.id == taskId }
        )
        persist(newExtras = updated, message = "已删除待办", refreshWidgets = false)
    }

    fun bindDormAndRecordPower(
        power: ParsedDormPower,
        binding: DormBindingIds,
        silent: Boolean = false,
    ) {
        val today = CampusDate.today()
        val label = String.format("%02d-%02d", today.m, today.d)
        val cur = _state.value.extras
        val roomName = power.roomCode.ifBlank { binding.roomName }.ifBlank { cur.dormRoom }
        val withBinding = if (binding.schoolId.isNotBlank() && binding.apartId.isNotBlank() &&
            binding.floorId.isNotBlank() && binding.roomId.isNotBlank()
        ) {
            cur.copy(
                dormSchoolId = binding.schoolId,
                dormApartId = binding.apartId,
                dormFloorId = binding.floorId,
                dormRoomId = binding.roomId,
            )
        } else cur

        val updated = CampusExtrasStore.recordPower(
            extras = withBinding,
            dateLabel = label,
            value = power.remaining,
            unit = power.unit,
            room = roomName,
            syncStamp = nowStamp(),
            used = power.used,
            meterTime = power.meterTime,
        )
        val roomNote = if (roomName.isNotBlank()) "（$roomName）" else ""
        persist(
            newExtras = updated,
            message = if (silent) null else "已绑定并记录剩余电量$roomNote：${power.remaining}${power.unit}",
            refreshWidgets = false,
        )
    }

    fun recordPowerReading(
        value: Float,
        unit: String,
        room: String = _state.value.extras.dormRoom,
        pageUrl: String = "",
        silent: Boolean = false,
    ) {
        val today = CampusDate.today()
        val label = String.format("%02d-%02d", today.m, today.d)
        val updated = CampusExtrasStore.recordPower(
            extras = _state.value.extras,
            dateLabel = label,
            value = value,
            unit = unit,
            room = room,
            syncStamp = nowStamp(),
            pageUrl = pageUrl,
        )
        persist(
            newExtras = updated,
            message = if (silent) null else "已记录宿舍电量：${value}${unit}",
            refreshWidgets = false,
        )
    }

    fun recordCapturedGrades(grades: List<GradeRecord>, pageUrl: String = "", silent: Boolean = true) {
        if (grades.isEmpty()) return
        val updated = _state.value.extras.copy(
            grades = grades,
            lastGradesSyncAt = nowStamp(),
            lastGradesUrl = pageUrl.ifBlank { _state.value.extras.lastGradesUrl },
        )
        persist(
            newExtras = updated,
            needsPortalLogin = false,
            message = if (silent) null else "已捕获 ${grades.size} 门成绩",
            refreshWidgets = false,
        )
    }

    fun recordCapturedLeaves(leaves: List<LeaveRecord>, pageUrl: String = "", silent: Boolean = true) {
        if (leaves.isEmpty()) return
        val updated = _state.value.extras.copy(
            leaves = leaves,
            lastLeaveSyncAt = nowStamp(),
            lastLeaveUrl = pageUrl.ifBlank { _state.value.extras.lastLeaveUrl },
        )
        persist(
            newExtras = updated,
            needsPortalLogin = false,
            message = if (silent) null else "已捕获 ${leaves.size} 条请假记录",
            refreshWidgets = false,
        )
    }

    fun recordCapturedRepairs(repairs: List<RepairRecord>, silent: Boolean = true) {
        if (repairs.isEmpty()) return
        val updated = _state.value.extras.copy(
            repairs = repairs,
            lastRepairSyncAt = nowStamp(),
        )
        persist(
            newExtras = updated,
            needsPortalLogin = false,
            message = if (silent) null else "已捕获 ${repairs.size} 条网络报修记录",
            refreshWidgets = false,
        )
    }

    fun markPortalLoggedIn() {
        if (_state.value.needsPortalLogin) {
            _state.value = _state.value.copy(needsPortalLogin = false)
        }
    }

    fun addCourse(edit: CourseEdit) {
        val st = _state.value
        val updated = CampusStore.addCourse(st.data, edit.copy(tableId = st.activeTable.id))
        persist(newData = updated, message = "已添加课程「${edit.courseName.trim()}」")
    }

    private fun valid(course: CourseBean): Boolean {
        if (_state.value.allCourses.any { it == course }) return true
        _state.update { it.copy(toastMessage = "课表已变化，请重新打开课程") }
        return false
    }

    fun updateCourse(course: CourseBean, edit: CourseEdit) {
        if (!valid(course)) return
        val detailIndex = course.detailIndex
        val st = _state.value
        val updated = CampusStore.updateDetailAndBase(st.data, detailIndex, edit.copy(tableId = st.activeTable.id))
        persist(newData = updated, message = "已更新课程「${edit.courseName.trim()}」")
    }

    fun deleteCourseThisWeek(course: CourseBean, week: Int) {
        if (!valid(course) || !course.inWeek(week)) return
        val detailIndex = course.detailIndex
        val st = _state.value
        val updated = CampusStore.deleteDetailThisWeek(st.data, detailIndex, week)
        persist(newData = updated, message = "已删除第 $week 周的该节课程")
    }

    fun deleteCourseAll(course: CourseBean) {
        if (!valid(course)) return
        val courseId = course.id
        val courseName = course.courseName
        val st = _state.value
        val updated = CampusStore.deleteCourse(st.data, courseId)
        persist(newData = updated, message = "已删除课程「$courseName」")
    }

    fun updateTableSettings(tableName: String, startDate: String, maxWeek: Int, nodes: Int, clocks: List<TimeDetail>?) {
        val st = _state.value
        if (st.allCourses.any { it.endWeek > maxWeek || it.startNode + it.step - 1 > nodes }) {
            _state.value = st.copy(toastMessage = "有课程超出新范围，请先调整课程")
            return
        }
        val updated = CampusStore.updateTableConfig(
            st.data,
            st.activeTable.id,
            tableName,
            startDate,
            maxWeek,
            nodes,
        )
        val today = CampusDate.today()
        val newCurWeek = TimeUtils.weekOf(startDate, today).coerceIn(1, maxWeek.coerceIn(1, 30))
        persist(newData = if (clocks == null) updated else CampusStore.setTimes(updated, st.activeTable.id, clocks), selectedWeek = newCurWeek, message = "课表设置已保存")
    }

    fun applySyncedWebCourses(
        imported: ImportedScheduleCourses,
        replaceExisting: Boolean,
        pageUrl: String = "",
        semester: String = "",
    ) {
        val st = _state.value
        val synced = CampusStore.applyImportedCourses(
            data = st.data,
            tableId = st.activeTable.id,
            imported = imported,
            replaceExisting = replaceExisting,
        )
        val updated = SemesterRules.bind(synced, semester, st.extras.account)
        val syncStamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
        prefs.edit().putString("last_sync_label", syncStamp).apply()
        val nextExtras = st.extras.copy(
            lastScheduleUrl = pageUrl.ifBlank { st.extras.lastScheduleUrl },
        )
        val modeText = if (replaceExisting) "覆盖" else "追加"
        persist(
            newData = updated,
            newExtras = nextExtras,
            selectedWeek = TimeUtils.weekOf(CampusStore.activeTable(updated).startDate, CampusDate.today()),
            lastSyncLabel = syncStamp,
            needsPortalLogin = false,
            message = "课表同步成功：已${modeText}同步 ${imported.edits.size} 条课程安排",
        )
    }

    fun exportBackupText(): String {
        val st = _state.value
        return CampusStore.exportActiveTable(st.data, st.activeTable.id)
    }

    fun exportCsvText(): String {
        val courses = _state.value.allCourses
        return if (courses.isEmpty()) {
            CampusImporters.CSV_TEMPLATE
        } else {
            CampusImporters.exportToCsv(courses)
        }
    }

    suspend fun importAuto(rawText: String, replaceExisting: Boolean = false): Result<String> = runCatching {
        val st = _state.value
        val (updated, msg) = withContext(Dispatchers.Default) {
            require(rawText.length <= 4 * 1024 * 1024) { "课表文件过大" }
            require(!CampusImporters.isWakeUpShareCodeText(rawText)) { "请从 WakeUp 导出为备份文件或 ICS 日历后再导入" }
            val id = st.activeTable.id
            when (val format = CampusImporters.detectFormat(rawText)) {
                ImportFormat.WAKEUP_BACKUP -> {
                    val backup = CampusBackup.importRows(rawText).getOrThrow()
                    CampusStore.applyBackup(st.data, backup, replaceExisting) to
                        ("已导入备份，共 " + backup.details.size + " 条安排")
                }
                ImportFormat.ICS, ImportFormat.CSV -> {
                    val parsed = if (format == ImportFormat.ICS) CampusImporters.importIcs(
                        rawText, st.activeTable, st.timeDetails,
                        alignStartDateToEarliestWeek = replaceExisting || st.allCourses.isEmpty()
                    ) else CampusImporters.importCsv(rawText, id)
                    val incoming = parsed.getOrThrow()
                    require(incoming.edits.size <= 2500) { "课程安排过多，请按学期导入" }
                    val base = if (replaceExisting) st.data.copy(semesters = st.data.semesters.filterNot { it.tableId == id }) else st.data
                    CampusStore.applyImportedCourses(base, id, incoming, replaceExisting) to
                        ("已导入 " + incoming.edits.size + " 条安排")
                }
                null -> error("请使用 WakeUp 备份、ICS 日历或 CSV 文件")
            }
        }
        check(_state.value.data === st.data) { "课表已变化，请重新导入" }
        val table = CampusStore.activeTable(updated)
        val week = TimeUtils.weekOf(table.startDate, CampusDate.today())
        persist(newData = updated, activeTableId = table.id, selectedWeek = week, message = msg)
        check(_state.value.data === updated) { "写入失败，请检查存储空间" }
        msg
    }

    fun clearMessage() {
        if (_state.value.toastMessage != null) {
            _state.value = _state.value.copy(toastMessage = null)
        }
    }
}
