package com.campus.schedule.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.campus.schedule.MainActivity
import com.campus.schedule.R
import com.campus.schedule.core.CampusDate
import com.campus.schedule.core.CampusStore
import com.campus.schedule.core.TimeUtils
import java.io.File
import java.time.LocalTime

/** 仿 newclass「下一节」2×2 精致桌面倒计时卡片。 */
class NextClassWidgetProvider : AppWidgetProvider() {

    override fun onAppWidgetOptionsChanged(context: Context, appWidgetManager: AppWidgetManager,
        appWidgetId: Int, newOptions: android.os.Bundle) {
        updateWidgets(context, appWidgetManager, intArrayOf(appWidgetId))
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        updateWidgets(context, appWidgetManager, appWidgetIds)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_REFRESH,
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED -> {
                val manager = AppWidgetManager.getInstance(context)
                val ids = manager.getAppWidgetIds(ComponentName(context, NextClassWidgetProvider::class.java))
                if (ids.isNotEmpty()) {
                    updateWidgets(context, manager, ids)
                }
            }
        }
    }

    companion object {
        const val ACTION_REFRESH = "com.campus.schedule.ACTION_REFRESH_NEXT_WIDGET"

        fun updateWidgets(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetIds: IntArray,
            data: com.campus.schedule.core.AppData = CampusStore.loadOrInit(File(context.filesDir, "campus_data.json")),
        ) {
            val table = CampusStore.activeTable(data)
            val today = CampusDate.today()
            val week = TimeUtils.weekOf(table.startDate, today)
            val timeDetails = CampusStore.effectiveTimeDetails(data, table.id)
            val todayCourses = CampusStore.coursesForDay(data, table.id, today.weekday(), week)

            val now = LocalTime.now()
            val nowMin = now.hour * 60 + now.minute

            val active = todayCourses.firstOrNull { c ->
                val (s, e) = CampusStore.courseTimeRange(c, timeDetails)
                val sm = TimeUtils.parseHhmm(s)
                val em = TimeUtils.parseHhmm(e)
                sm != null && em != null && TimeUtils.isInClass(nowMin, sm, em)
            }
            val next = todayCourses.firstOrNull { c ->
                val (s, _) = CampusStore.courseTimeRange(c, timeDetails)
                val sm = TimeUtils.parseHhmm(s)
                sm != null && nowMin < sm
            }

            val badge: String
            val courseTitle: String
            val timeLine: String
            val roomLine: String

            when {
                active != null -> {
                    val (s, e) = CampusStore.courseTimeRange(active, timeDetails)
                    
                    badge = "下课 " + e
                    courseTitle = active.courseName
                    timeLine = "$s - $e · 第${active.startNode}-${active.startNode + active.step - 1}节"
                    roomLine = if (active.room.isNotBlank()) "@${active.room}" else "进行中"
                }
                next != null -> {
                    val (s, e) = CampusStore.courseTimeRange(next, timeDetails)
                    badge = "上课 " + s
                    courseTitle = next.courseName
                    timeLine = "$s - $e · 第${next.startNode}-${next.startNode + next.step - 1}节"
                    roomLine = if (next.room.isNotBlank()) "@${next.room}" else "准备上课"
                }
                else -> {
                    val tomorrow = today.addDays(1)
                    val tmWeek = TimeUtils.weekOf(table.startDate, tomorrow)
                    val tmFirst = CampusStore.coursesForDay(data, table.id, tomorrow.weekday(), tmWeek).firstOrNull()
                    if (tmFirst != null) {
                        val (s, e) = CampusStore.courseTimeRange(tmFirst, timeDetails)
                        badge = "明日首节 · 第${tmWeek}周"
                        courseTitle = tmFirst.courseName
                        timeLine = "明天 $s - $e"
                        roomLine = if (tmFirst.room.isNotBlank()) "@${tmFirst.room}" else "提前准备"
                    } else {
                        badge = "第 $week 周"
                        courseTitle = if (todayCourses.isEmpty()) "今日无课 ✨" else "今日已结课 🎉"
                        timeLine = "明天也没有课"
                        roomLine = "好好休息吧"
                    }
                }
            }

            val openAppIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openAppPending = PendingIntent.getActivity(
                context,
                3001,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val refreshIntent = Intent(context, NextClassWidgetProvider::class.java).apply {
                action = ACTION_REFRESH
            }
            val refreshPending = PendingIntent.getBroadcast(
                context,
                3002,
                refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val goal = (active ?: next)?.let { c ->
                val range = CampusStore.courseTimeRange(c, timeDetails)
                TimeUtils.parseHhmm(if (active != null) range.second else range.first)
            }
            val base = goal?.let { android.os.SystemClock.elapsedRealtime() + it * 60000L - now.toNanoOfDay() / 1000000L }
            val alarm = context.getSystemService(android.app.AlarmManager::class.java)
            if (base != null) {
                // 不申请精确闹钟权限，也不唤醒休眠设备。系统可延迟切换，始终同时保留绝对时间。
                alarm?.set(android.app.AlarmManager.ELAPSED_REALTIME, base, refreshPending)
            } else alarm?.cancel(refreshPending)
            for (id in appWidgetIds) {
                val views = RemoteViews(context.packageName, R.layout.widget_next_class)
                val height = appWidgetManager.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 110)
                val timer = base != null && height >= 130 * context.resources.configuration.fontScale
                views.setViewVisibility(R.id.widget_countdown, if (timer) android.view.View.VISIBLE else android.view.View.GONE)
                views.setChronometerCountDown(R.id.widget_countdown, true)
                views.setChronometer(R.id.widget_countdown, base ?: 0L, null, timer)
                views.setTextViewText(R.id.widget_next_badge, badge)
                views.setTextViewText(R.id.widget_next_course, courseTitle)
                views.setTextViewText(R.id.widget_next_time, timeLine)
                views.setTextViewText(R.id.widget_next_room, roomLine)
                views.setOnClickPendingIntent(R.id.widget_next_root, openAppPending)
                views.setOnClickPendingIntent(R.id.widget_next_refresh, refreshPending)
                appWidgetManager.updateAppWidget(id, views)
            }
        }
    }
}
