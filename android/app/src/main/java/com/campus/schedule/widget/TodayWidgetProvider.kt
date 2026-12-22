package com.campus.schedule.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.campus.schedule.MainActivity
import com.campus.schedule.R
import com.campus.schedule.core.CampusDate
import com.campus.schedule.core.CampusStore
import com.campus.schedule.core.TimeUtils
import java.io.File

class TodayWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        updateWidgets(context, appWidgetManager, appWidgetIds)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        updateSingleWidget(context, appWidgetManager, appWidgetId, newOptions)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_REFRESH,
            "miui.appwidget.action.APPWIDGET_UPDATE",
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED -> {
                val manager = AppWidgetManager.getInstance(context)
                val ids = manager.getAppWidgetIds(ComponentName(context, TodayWidgetProvider::class.java))
                if (ids.isNotEmpty()) {
                    updateWidgets(context, manager, ids)
                }
            }
        }
    }

    companion object {
        const val ACTION_REFRESH = "com.campus.schedule.ACTION_REFRESH_TODAY_WIDGET"
        private val WEEKDAY_CN = listOf("一", "二", "三", "四", "五", "六", "日")

        private val CARD_DRAWABLES = intArrayOf(
            R.drawable.widget_card_0,
            R.drawable.widget_card_1,
            R.drawable.widget_card_2,
            R.drawable.widget_card_3,
            R.drawable.widget_card_4,
            R.drawable.widget_card_5,
            R.drawable.widget_card_6,
            R.drawable.widget_card_7,
        )

        private val CARD_FG_COLORS = intArrayOf(
            R.color.widget_card_fg_0,
            R.color.widget_card_fg_1,
            R.color.widget_card_fg_2,
            R.color.widget_card_fg_3,
            R.color.widget_card_fg_4,
            R.color.widget_card_fg_5,
            R.color.widget_card_fg_6,
            R.color.widget_card_fg_7,
        )

        fun updateWidgets(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetIds: IntArray,
            data: com.campus.schedule.core.AppData = CampusStore.loadOrInit(File(context.filesDir, "campus_data.json")),
        ) {
            for (widgetId in appWidgetIds) {
                updateSingleWidget(context, appWidgetManager, widgetId, appWidgetManager.getAppWidgetOptions(widgetId), data)
            }
        }

        private fun updateSingleWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            widgetId: Int,
            options: Bundle?,
            data: com.campus.schedule.core.AppData = CampusStore.loadOrInit(File(context.filesDir, "campus_data.json")),
        ) {
            val table = CampusStore.activeTable(data)
            val today = CampusDate.today()
            val week = TimeUtils.weekOf(table.startDate, today)
            val timeDetails = CampusStore.effectiveTimeDetails(data, table.id)
            val todayCourses = CampusStore.coursesForDay(data, table.id, today.weekday(), week)

            val tomorrow = today.addDays(1)
            val tomorrowWeek = TimeUtils.weekOf(table.startDate, tomorrow)
            val tomorrowCount = CampusStore.coursesForDay(data, table.id, tomorrow.weekday(), tomorrowWeek).size

            val dayChar = WEEKDAY_CN.getOrElse(today.weekday() - 1) { "" }
            val titleText = "${today.m}月${today.d}日 周$dayChar"
            val subtitleText = if (week in 1..table.maxWeek) {
                "第 $week 周 · 今日 ${todayCourses.size} 节课"
            } else {
                "${table.tableName} · 非学期周次"
            }
            val emptyText = if (tomorrowCount > 0) {
                "今天没有课，好好休息吧 ✨\n明天有 $tomorrowCount 节课"
            } else {
                "今天没有课，好好休息吧 ✨"
            }

            val openAppIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openAppPending = PendingIntent.getActivity(
                context,
                1001,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val refreshIntent = Intent(context, TodayWidgetProvider::class.java).apply {
                action = ACTION_REFRESH
            }
            val refreshPending = PendingIntent.getBroadcast(
                context,
                1002,
                refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val views = RemoteViews(context.packageName, R.layout.widget_today)
            views.setTextViewText(R.id.widget_today_title, titleText)
            views.setTextViewText(R.id.widget_today_subtitle, subtitleText)
            views.setTextViewText(R.id.widget_today_empty, emptyText)
            views.setOnClickPendingIntent(R.id.widget_today_root, openAppPending)
            views.setOnClickPendingIntent(R.id.widget_today_header, openAppPending)
            views.setOnClickPendingIntent(R.id.widget_today_refresh, refreshPending)

            views.removeAllViews(R.id.widget_today_list_container)
            if (todayCourses.isEmpty()) {
                views.setViewVisibility(R.id.widget_today_list_container, View.GONE)
                views.setViewVisibility(R.id.widget_today_empty, View.VISIBLE)
            } else {
                views.setViewVisibility(R.id.widget_today_list_container, View.VISIBLE)
                views.setViewVisibility(R.id.widget_today_empty, View.GONE)

                val heightDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 160)?.takeIf { it > 0 } ?: 160
                val maxVisible = ((heightDp - 68) / (48 * context.resources.configuration.fontScale)).toInt().coerceIn(1, 8)
                val shown = todayCourses.take(maxVisible)

                for (course in shown) {
                    val item = RemoteViews(context.packageName, R.layout.widget_today_item)
                    val colorIdx = Math.floorMod(course.id, CARD_DRAWABLES.size)
                    val fgColor = ContextCompat.getColor(context, CARD_FG_COLORS[colorIdx])
                    val (startClock, endClock) = CampusStore.courseTimeRange(course, timeDetails)
                    val endNode = course.startNode + course.step - 1

                    item.setInt(R.id.widget_item_root, "setBackgroundResource", CARD_DRAWABLES[colorIdx])
                    item.setTextViewText(R.id.widget_item_name, course.courseName)
                    item.setTextColor(R.id.widget_item_name, fgColor)

                    val metaParts = buildList {
                        add("$startClock-$endClock")
                        if (course.room.isNotBlank()) add("@${course.room}")
                        if (course.teacher.isNotBlank()) add(course.teacher)
                    }
                    item.setTextViewText(R.id.widget_item_meta, metaParts.joinToString(" · "))
                    item.setTextColor(R.id.widget_item_meta, fgColor)

                    item.setTextViewText(R.id.widget_item_nodes, "${course.startNode}-${endNode}节")
                    item.setTextColor(R.id.widget_item_nodes, fgColor)
                    item.setOnClickPendingIntent(R.id.widget_item_root, openAppPending)

                    views.addView(R.id.widget_today_list_container, item)
                }

                if (todayCourses.size > maxVisible) {
                    val more = RemoteViews(context.packageName, R.layout.widget_today_more)
                    more.setTextViewText(
                        R.id.widget_today_more_text,
                        "还有 ${todayCourses.size - maxVisible} 节课，点击查看全部",
                    )
                    views.addView(R.id.widget_today_list_container, more)
                }
            }

            appWidgetManager.updateAppWidget(widgetId, views)
        }
    }
}
