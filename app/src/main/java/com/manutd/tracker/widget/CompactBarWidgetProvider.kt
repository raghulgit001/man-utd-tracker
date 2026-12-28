package com.manutd.tracker.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle

class CompactBarWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        BarcelonaWidgetUpdater.updateAll(context)
    }
    override fun onAppWidgetOptionsChanged(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle?) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        BarcelonaWidgetUpdater.updateAll(context)
    }
    override fun onReceive(context: Context, intent: Intent) {
        runCatching { super.onReceive(context, intent) }
        BarcelonaWidgetUpdater.updateAll(context)
    }
}
