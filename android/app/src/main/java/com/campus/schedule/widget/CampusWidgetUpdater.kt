package com.campus.schedule.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context

object CampusWidgetUpdater {

    private val executor = java.util.concurrent.Executors.newSingleThreadExecutor()
    fun refreshAll(context: Context) {
        val app = context.applicationContext
        executor.execute { runCatching { refresh(app) } }
    }

    private fun refresh(context: Context) {
        val data by lazy { com.campus.schedule.core.CampusStore.loadOrInit(java.io.File(context.filesDir, "campus_data.json")) }
        val appContext = context.applicationContext
        val manager = AppWidgetManager.getInstance(appContext)

        val todayIds = manager.getAppWidgetIds(ComponentName(appContext, TodayWidgetProvider::class.java))
        if (todayIds.isNotEmpty()) {
            TodayWidgetProvider.updateWidgets(appContext, manager, todayIds, data)
        }

        val weekIds = manager.getAppWidgetIds(ComponentName(appContext, WeekWidgetProvider::class.java))
        if (weekIds.isNotEmpty()) {
            WeekWidgetProvider.updateWidgets(appContext, manager, weekIds, data)
        }

        val nextIds = manager.getAppWidgetIds(ComponentName(appContext, NextClassWidgetProvider::class.java))
        if (nextIds.isNotEmpty()) {
            NextClassWidgetProvider.updateWidgets(appContext, manager, nextIds, data)
        }
    }

    fun requestPinTodayWidget(context: Context): Boolean =
        requestPin(context, TodayWidgetProvider::class.java)

    fun requestPinWeekWidget(context: Context): Boolean =
        requestPin(context, WeekWidgetProvider::class.java)

    fun requestPinNextClassWidget(context: Context): Boolean =
        requestPin(context, NextClassWidgetProvider::class.java)

    private fun requestPin(context: Context, providerClass: Class<*>): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        if (!manager.isRequestPinAppWidgetSupported) return false
        return runCatching {
            manager.requestPinAppWidget(ComponentName(context, providerClass), null, null)
        }.getOrDefault(false)
    }
}
