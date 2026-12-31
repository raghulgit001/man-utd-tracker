package com.manutd.tracker.data

import android.content.Context

object WidgetPrefs {
    private const val PREF_NAME = "manutd_tracker_prefs"
    private const val KEY_OPACITY = "w_opacity"
    private const val KEY_TINT = "w_tint"
    private const val KEY_SPOILER_BLUR = "w_spoiler_blur"
    private const val KEY_APP_SPOILERS = "app_hide_spoilers"
    private const val KEY_SHOW_VENUE = "w_show_venue"
    private const val KEY_SHOW_SCORERS = "w_show_scorers"
    private const val KEY_COMPACT_CD = "w_compact_cd"
    private const val KEY_SHOW_STADIUM = "w_show_stadium"
    private const val KEY_SHOW_NEWS = "w_show_news"
    private const val KEY_TIER1_NOTIFS = "w_tier1_notifs"
    private const val KEY_SHOW_TW = "w_show_tw"
    private const val KEY_TIER1_CLOSED_ONLY = "w_tier1_closed_only"
    private const val KEY_TW_DEMO = "w_tw_demo"
    private const val KEY_LAST_NOTIFIED = "w_last_notified_story_id"
    private const val KEY_LAST_MATCH_ALERT = "w_last_match_alert_key"
    private const val KEY_ALERT_KO = "w_alert_ko"
    private const val KEY_ALERT_GOALS = "w_alert_goals"
    private const val KEY_ALERT_CARDS = "w_alert_cards"
    private const val KEY_ALERT_HTFT = "w_alert_htft"
    private const val KEY_DEMO_PHASE = "w_demo_phase"
    private const val KEY_LAST_SYNC = "last_sync_label"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun loadWidgetSettings(context: Context): WidgetSettings {
        val p = prefs(context)
        val tint = runCatching { WidgetTint.valueOf(p.getString(KEY_TINT, WidgetTint.MINIMAL.name)!!) }
            .getOrDefault(WidgetTint.MINIMAL)
        val demo = runCatching { DemoPhase.valueOf(p.getString(KEY_DEMO_PHASE, DemoPhase.REAL.name)!!) }
            .getOrDefault(DemoPhase.REAL)
        val twDemo = runCatching { TransferWindowDemo.valueOf(p.getString(KEY_TW_DEMO, TransferWindowDemo.AUTO.name)!!) }
            .getOrDefault(TransferWindowDemo.AUTO)
        return WidgetSettings(
            opacityPercent = p.getInt(KEY_OPACITY, 46).coerceIn(20, 85),
            tint = tint,
            spoilerBlur = p.getBoolean(KEY_SPOILER_BLUR, false),
            showVenue = p.getBoolean(KEY_SHOW_VENUE, true),
            showScorers = p.getBoolean(KEY_SHOW_SCORERS, true),
            compactCountdown = p.getBoolean(KEY_COMPACT_CD, false),
            showStadiumBg = p.getBoolean(KEY_SHOW_STADIUM, true),
            showNewsTicker = p.getBoolean(KEY_SHOW_NEWS, true),
            tier1Notifications = p.getBoolean(KEY_TIER1_NOTIFS, false),
            showTransferWindow = p.getBoolean(KEY_SHOW_TW, true),
            tier1OnlyWhenClosed = p.getBoolean(KEY_TIER1_CLOSED_ONLY, true),
            transferWindowDemo = twDemo,
            demoPhase = demo,
            matchAlertsKickoff = p.getBoolean(KEY_ALERT_KO, false),
            matchAlertsGoals = p.getBoolean(KEY_ALERT_GOALS, false),
            matchAlertsCards = p.getBoolean(KEY_ALERT_CARDS, false),
            matchAlertsHalfFull = p.getBoolean(KEY_ALERT_HTFT, false)
        )
    }

    fun saveWidgetSettings(context: Context, s: WidgetSettings) {
        prefs(context).edit()
            .putInt(KEY_OPACITY, s.opacityPercent.coerceIn(20, 85))
            .putString(KEY_TINT, s.tint.name)
            .putBoolean(KEY_SPOILER_BLUR, s.spoilerBlur)
            .putBoolean(KEY_SHOW_VENUE, s.showVenue)
            .putBoolean(KEY_SHOW_SCORERS, s.showScorers)
            .putBoolean(KEY_COMPACT_CD, s.compactCountdown)
            .putBoolean(KEY_SHOW_STADIUM, s.showStadiumBg)
            .putBoolean(KEY_SHOW_NEWS, s.showNewsTicker)
            .putBoolean(KEY_TIER1_NOTIFS, s.tier1Notifications)
            .putBoolean(KEY_SHOW_TW, s.showTransferWindow)
            .putBoolean(KEY_TIER1_CLOSED_ONLY, s.tier1OnlyWhenClosed)
            .putString(KEY_TW_DEMO, s.transferWindowDemo.name)
            .putString(KEY_DEMO_PHASE, s.demoPhase.name)
            .putBoolean(KEY_ALERT_KO, s.matchAlertsKickoff)
            .putBoolean(KEY_ALERT_GOALS, s.matchAlertsGoals)
            .putBoolean(KEY_ALERT_CARDS, s.matchAlertsCards)
            .putBoolean(KEY_ALERT_HTFT, s.matchAlertsHalfFull)
            .apply()
    }

    fun isAppSpoilerHidden(context: Context): Boolean = prefs(context).getBoolean(KEY_APP_SPOILERS, false)
    fun setAppSpoilerHidden(context: Context, hidden: Boolean) {
        prefs(context).edit().putBoolean(KEY_APP_SPOILERS, hidden).apply()
    }

    fun getPollPick(context: Context, matchId: String): String? =
        prefs(context).getString("poll_$matchId", null)

    fun setPollPick(context: Context, matchId: String, pick: String) {
        prefs(context).edit().putString("poll_$matchId", pick).apply()
    }

    fun getLastSyncLabel(context: Context): String =
        prefs(context).getString(KEY_LAST_SYNC, "Bundled snapshot (29 Dec 2026)") ?: "Bundled snapshot"

    fun setLastSyncLabel(context: Context, label: String) {
        prefs(context).edit().putString(KEY_LAST_SYNC, label).apply()
    }

    fun getLastNotifiedStoryId(context: Context): String? =
        prefs(context).getString(KEY_LAST_NOTIFIED, null)

    fun setLastNotifiedStoryId(context: Context, id: String) {
        prefs(context).edit().putString(KEY_LAST_NOTIFIED, id).apply()
    }

    fun getLastMatchAlertKey(context: Context): String? =
        prefs(context).getString(KEY_LAST_MATCH_ALERT, null)

    fun setLastMatchAlertKey(context: Context, key: String) {
        prefs(context).edit().putString(KEY_LAST_MATCH_ALERT, key).apply()
    }
}
