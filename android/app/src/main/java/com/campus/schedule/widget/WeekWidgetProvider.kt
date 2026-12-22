package com.campus.schedule.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.campus.schedule.MainActivity
import com.campus.schedule.R
import com.campus.schedule.core.CampusDate
import com.campus.schedule.core.CampusStore
import com.campus.schedule.core.TimeUtils
import java.io.File

/**
 * 100% 纯原生 RemoteViews 本周课表小组件：
 * - 不传任何大 Bitmap（彻底杜绝 Android 1MB Binder IPC 拦截导致空白/加载失败）
 * - 不依赖后台 Service（彻底杜绝 MIUI 省电策略拦截）
 * - Android 12+（含 Redmi Note 12 Turbo Android 13）支持按桌面尺寸精准自适应行高与连堂合并
 */
class WeekWidgetProvider : AppWidgetProvider() {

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

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
        for (id in appWidgetIds) {
            prefs.remove(keyFor(id)).remove("week_table_" + id)
        }
        prefs.apply()
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            "miui.appwidget.action.APPWIDGET_UPDATE",
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED -> {
                val manager = AppWidgetManager.getInstance(context)
                val ids = manager.getAppWidgetIds(ComponentName(context, WeekWidgetProvider::class.java))
                if (ids.isNotEmpty()) {
                    updateWidgets(context, manager, ids)
                }
                return
            }
        }

        val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val curOffset = prefs.getInt(keyFor(widgetId), 0)
        val newOffset = when (intent.action) {
            ACTION_PREV -> curOffset - 1
            ACTION_NEXT -> curOffset + 1
            ACTION_NOW -> 0
            else -> return
        }
        prefs.edit().putInt(keyFor(widgetId), newOffset).apply()

        val manager = AppWidgetManager.getInstance(context)
        updateSingleWidget(context, manager, widgetId, manager.getAppWidgetOptions(widgetId))
    }

    companion object {
        const val ACTION_PREV = "com.campus.schedule.ACTION_WEEK_WIDGET_PREV"
        const val ACTION_NEXT = "com.campus.schedule.ACTION_WEEK_WIDGET_NEXT"
        const val ACTION_NOW = "com.campus.schedule.ACTION_WEEK_WIDGET_NOW"
        private const val PREFS_NAME = "campus_week_widget_prefs"

        private val WEEKDAY_SHORT = listOf("一", "二", "三", "四", "五", "六", "日")

        private val DAY_HEADER_IDS = intArrayOf(
            R.id.widget_day_header_1,
            R.id.widget_day_header_2,
            R.id.widget_day_header_3,
            R.id.widget_day_header_4,
            R.id.widget_day_header_5,
            R.id.widget_day_header_6,
            R.id.widget_day_header_7,
        )

        private val DAY_COL_IDS = intArrayOf(
            R.id.widget_col_1,
            R.id.widget_col_2,
            R.id.widget_col_3,
            R.id.widget_col_4,
            R.id.widget_col_5,
            R.id.widget_col_6,
            R.id.widget_col_7,
        )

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

        private fun keyFor(widgetId: Int): String = "week_offset_$widgetId"

        fun updateWidgets(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetIds: IntArray,
            data: com.campus.schedule.core.AppData = CampusStore.loadOrInit(File(context.filesDir, "campus_data.json")),
        ) {
            for (id in appWidgetIds) {
                updateSingleWidget(context, appWidgetManager, id, appWidgetManager.getAppWidgetOptions(id), data)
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
            val maxWeek = table.maxWeek.coerceIn(1, 30)
            val realWeek = TimeUtils.weekOf(table.startDate, today)
            val baseWeek = realWeek.coerceIn(1, maxWeek)

            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val tableKey = "week_table_" + widgetId
            val sameTable = prefs.getInt(tableKey, -1) == table.id
            val rawOffset = if (sameTable) prefs.getInt(keyFor(widgetId), 0) else 0
            val targetWeek = (baseWeek + rawOffset).coerceIn(1, maxWeek)
            val clampedOffset = targetWeek - baseWeek
            if (!sameTable || clampedOffset != rawOffset) {
                prefs.edit().putInt(tableKey, table.id).putInt(keyFor(widgetId), clampedOffset).apply()
            }

            val nodes = table.nodes.coerceIn(1, 20)
            val courses = CampusStore.coursesForWeek(data, table.id, targetWeek)
            val timeDetails = CampusStore.effectiveTimeDetails(data, table.id).associateBy { it.node }
            val weekDays = TimeUtils.weekDays(table.startDate, targetWeek)

            // 按桌面当前高度自适应每节行高（MIUI 竖屏取 MAX_HEIGHT）
            val heightDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 340)?.takeIf { it > 0 } ?: 340
            val availGridDp = (heightDp - 84).coerceAtLeast(1)
            val rowHeightDp = (availGridDp.toFloat() / nodes.toFloat()).coerceIn(16f, 36f)

            val openAppIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openAppPending = PendingIntent.getActivity(
                context,
                2000 + widgetId,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            fun navPending(action: String, reqOffset: Int): PendingIntent {
                val i = Intent(context, WeekWidgetProvider::class.java).apply {
                    this.action = action
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                }
                return PendingIntent.getBroadcast(
                    context,
                    widgetId * 10 + reqOffset,
                    i,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            }

            val width = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 110) ?: 110
            val conflict = com.campus.schedule.core.DisplayPolicy.overlaps(courses)
            if (!com.campus.schedule.core.DisplayPolicy.widgetGrid(width, heightDp,
                    context.resources.configuration.fontScale, nodes, Build.VERSION.SDK_INT >= 31) || conflict) {
                val summary = RemoteViews(context.packageName, R.layout.widget_week_summary)
                summary.setTextViewText(R.id.widget_week_title, "第 " + targetWeek + " 周 · " + courses.size + " 节")
                val rows = courses.joinToString("\n") {
                    "周" + WEEKDAY_SHORT.getOrElse(it.day - 1) { "?" } + " " + it.startNode + " " + it.courseName
                }
                summary.setTextViewText(R.id.widget_week_summary,
                    (if (conflict) "有重叠课程，点按查看\n" else "") + rows.ifBlank { "本周暂无课" })
                summary.setOnClickPendingIntent(R.id.widget_week_root, openAppPending)
                summary.setOnClickPendingIntent(R.id.widget_week_prev, navPending(ACTION_PREV, 1))
                summary.setOnClickPendingIntent(R.id.widget_week_now, navPending(ACTION_NOW, 2))
                summary.setOnClickPendingIntent(R.id.widget_week_next, navPending(ACTION_NEXT, 3))
                appWidgetManager.updateAppWidget(widgetId, summary)
                return
            }
            val views = RemoteViews(context.packageName, R.layout.widget_week)
            val badge = if (targetWeek == realWeek) "（本周）" else ""
            views.setTextViewText(R.id.widget_week_title, "Campus · 第 $targetWeek 周$badge")

            views.setOnClickPendingIntent(R.id.widget_week_root, openAppPending)
            views.setOnClickPendingIntent(R.id.widget_week_title, openAppPending)
            views.setOnClickPendingIntent(R.id.widget_week_grid, openAppPending)
            views.setOnClickPendingIntent(R.id.widget_week_prev, navPending(ACTION_PREV, 1))
            views.setOnClickPendingIntent(R.id.widget_week_now, navPending(ACTION_NOW, 2))
            views.setOnClickPendingIntent(R.id.widget_week_next, navPending(ACTION_NEXT, 3))

            // 填充 7 天表头（高亮今天）
            val normalDayColor = ContextCompat.getColor(context, R.color.widget_text_primary)
            val pillFgColor = ContextCompat.getColor(context, R.color.widget_pill_text)
            val todayColBg = ContextCompat.getColor(context, R.color.widget_today_col)
            for (idx in 0 until 7) {
                val (_, m, d) = weekDays[idx]
                val isToday = targetWeek == realWeek && today.m == m && today.d == d
                val headerId = DAY_HEADER_IDS[idx]
                views.setTextViewText(headerId, "${WEEKDAY_SHORT[idx]}\n$m/$d")
                views.setTextColor(headerId, if (isToday) pillFgColor else normalDayColor)
                views.setInt(
                    headerId,
                    "setBackgroundResource",
                    if (isToday) R.drawable.widget_pill_bg else 0,
                )
                views.setInt(
                    DAY_COL_IDS[idx],
                    "setBackgroundColor",
                    if (isToday) todayColBg else 0,
                )
            }

            // 左侧节次与上课时间列
            views.removeAllViews(R.id.widget_col_time)
            for (n in 1..nodes) {
                val cell = RemoteViews(context.packageName, R.layout.widget_week_node_cell)
                cell.setTextViewText(R.id.widget_node_num, "$n")
                cell.setTextViewText(R.id.widget_node_time, timeDetails[n]?.startTime ?: "")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    cell.setViewLayoutHeight(R.id.widget_node_cell, rowHeightDp, TypedValue.COMPLEX_UNIT_DIP)
                }
                views.addView(R.id.widget_col_time, cell)
            }

            // 7 天课程列：按节次顺序填充空槽与合并后的连堂课程卡片
            val byDay = courses.groupBy { it.day }
            for (day in 1..7) {
                val colId = DAY_COL_IDS[day - 1]
                views.removeAllViews(colId)
                val dayCourses = byDay[day].orEmpty().sortedBy { it.startNode }
                var cursor = 1

                for (course in dayCourses) {
                    val startNode = course.startNode.coerceIn(1, nodes)
                    if (startNode < cursor) continue // 跳过重叠节次避免撑破高度
                    val endNode = (startNode + course.step - 1).coerceIn(startNode, nodes)
                    val span = endNode - startNode + 1

                    if (startNode > cursor) {
                        val gap = startNode - cursor
                        addSpacer(context, views, colId, gap, rowHeightDp)
                    }

                    val card = RemoteViews(context.packageName, R.layout.widget_week_course_card)
                    val colorIdx = Math.floorMod(course.id, CARD_DRAWABLES.size)
                    val fgColor = ContextCompat.getColor(context, CARD_FG_COLORS[colorIdx])
                    val text = if (course.room.isNotBlank()) {
                        "${course.courseName}\n@${course.room}"
                    } else {
                        course.courseName
                    }
                    card.setTextViewText(R.id.widget_course_card, text)
                    card.setTextColor(R.id.widget_course_card, fgColor)
                    card.setInt(R.id.widget_course_card, "setBackgroundResource", CARD_DRAWABLES[colorIdx])
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        card.setViewLayoutHeight(R.id.widget_course_slot, span * rowHeightDp, TypedValue.COMPLEX_UNIT_DIP)
                    }
                    card.setOnClickPendingIntent(R.id.widget_course_slot, openAppPending)
                    views.addView(colId, card)
                    if (Build.VERSION.SDK_INT < 31) {
                        repeat(span - 1) {
                            val continuation = RemoteViews(context.packageName, R.layout.widget_week_course_card)
                            continuation.setTextViewText(R.id.widget_course_card, if (it == 0) course.room else "")
                            continuation.setTextColor(R.id.widget_course_card, fgColor)
                            continuation.setInt(R.id.widget_course_card, "setBackgroundResource", CARD_DRAWABLES[colorIdx])
                            continuation.setOnClickPendingIntent(R.id.widget_course_slot, openAppPending)
                            views.addView(colId, continuation)
                        }
                    }

                    cursor = endNode + 1
                }

                if (cursor <= nodes) {
                    addSpacer(context, views, colId, nodes - cursor + 1, rowHeightDp)
                }
            }

            appWidgetManager.updateAppWidget(widgetId, views)
        }

        private fun addSpacer(
            context: Context,
            parent: RemoteViews,
            colId: Int,
            gapNodes: Int,
            rowHeightDp: Float,
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val spacer = RemoteViews(context.packageName, R.layout.widget_week_spacer)
                spacer.setViewLayoutHeight(R.id.widget_spacer_box, gapNodes * rowHeightDp, TypedValue.COMPLEX_UNIT_DIP)
                parent.addView(colId, spacer)
            } else {
                repeat(gapNodes) {
                    parent.addView(colId, RemoteViews(context.packageName, R.layout.widget_week_spacer))
                }
            }
        }
    }
}
