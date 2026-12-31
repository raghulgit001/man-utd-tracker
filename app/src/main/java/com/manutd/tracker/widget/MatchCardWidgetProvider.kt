package com.manutd.tracker.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle
import com.manutd.tracker.data.ClubRepository
import com.manutd.tracker.data.LiveMatchClient
import com.manutd.tracker.data.MatchStateMachine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MatchCardWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        BarcelonaWidgetUpdater.updateAll(context)
        maybeFetchLiveInBackground(context)
    }

    override fun onAppWidgetOptionsChanged(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle?) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        BarcelonaWidgetUpdater.updateAll(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        runCatching { super.onReceive(context, intent) }
        BarcelonaWidgetUpdater.updateAll(context)
        if (intent.action == BarcelonaWidgetUpdater.ACTION_WIDGET_REFRESH) {
            maybeFetchLiveInBackground(context)
        }
    }

    private fun maybeFetchLiveInBackground(context: Context) {
        val appCtx = context.applicationContext ?: context
        val feed = runCatching { ClubRepository.loadFeed(appCtx) }.getOrNull() ?: return
        val now = System.currentTimeMillis()
        val overlay = LiveMatchClient.loadCachedOverlay(appCtx)
        val cachedStandings = LiveMatchClient.loadCachedStandings(appCtx)
        val inMatchWindow = LiveMatchClient.isInActiveWindow(feed.fixtures, overlay, now)
        val standingsStale = cachedStandings == null || (now - cachedStandings.fetchedAtMillis) > 10 * 60_000L
        if (!inMatchWindow && !standingsStale) return

        val pending = runCatching { goAsync() }.getOrNull()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                var changed = false
                if (inMatchWindow) {
                    val res = LiveMatchClient.refreshFromEspn(appCtx, minIntervalMs = 25_000L)
                    if (res.isSuccess && res.getOrNull() != null) {
                        changed = true
                        val fresh = res.getOrNull()
                        if (fresh != null && fresh.statusCode in MatchStateMachine.FINISHED_CODES) {
                            LiveMatchClient.refreshStandings(appCtx, minIntervalMs = 0L)
                        }
                    }
                }
                if (standingsStale) {
                    val stRes = LiveMatchClient.refreshStandings(appCtx, minIntervalMs = 60_000L)
                    if (stRes.isSuccess && stRes.getOrNull() != null) changed = true
                }
                if (changed) {
                    BarcelonaWidgetUpdater.updateAll(appCtx)
                }
            } finally {
                runCatching { pending?.finish() }
            }
        }
    }
}
