package com.manutd.tracker.widget

import android.content.BroadcastReceiver
import android.content.Context
import com.manutd.tracker.data.ClubRepository
import com.manutd.tracker.data.LiveMatchClient
import com.manutd.tracker.data.MatchStateMachine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

object WidgetRefreshHelper {
    fun maybeFetchLiveInBackground(
        receiver: BroadcastReceiver,
        context: Context,
        force: Boolean = false
    ) {
        val appCtx = context.applicationContext ?: context
        val feed = runCatching { ClubRepository.loadFeed(appCtx) }.getOrNull() ?: return
        val now = System.currentTimeMillis()
        val overlay = LiveMatchClient.loadCachedOverlay(appCtx)
        val cachedStandings = LiveMatchClient.loadCachedStandings(appCtx)
        val inMatchWindow = LiveMatchClient.isInActiveWindow(feed.fixtures, overlay, now)
        val standingsStale = cachedStandings == null || (now - cachedStandings.fetchedAtMillis) > 10 * 60_000L
        if (!force && !inMatchWindow && !standingsStale) return

        val pending = runCatching { receiver.goAsync() }.getOrNull()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                var changed = false
                if (force || inMatchWindow) {
                    val res = LiveMatchClient.refreshFromEspn(appCtx, minIntervalMs = if (force) 0L else 25_000L)
                    if (res.isSuccess && res.getOrNull() != null) {
                        changed = true
                        val fresh = res.getOrNull()
                        if (fresh != null && fresh.statusCode in MatchStateMachine.FINISHED_CODES) {
                            LiveMatchClient.refreshStandings(appCtx, minIntervalMs = 0L)
                        }
                    }
                }
                if (force || standingsStale) {
                    val stRes = LiveMatchClient.refreshStandings(appCtx, minIntervalMs = if (force) 0L else 60_000L)
                    if (stRes.isSuccess && stRes.getOrNull() != null) changed = true
                }
                if (force || standingsStale) {
                    val scRes = LiveMatchClient.refreshSchedule(appCtx, minIntervalMs = if (force) 0L else 30L * 60_000L)
                    if (scRes.isSuccess) changed = true
                }
                if (changed || force) {
                    BarcelonaWidgetUpdater.updateAll(appCtx)
                }
            } finally {
                runCatching { pending?.finish() }
            }
        }
    }
}
