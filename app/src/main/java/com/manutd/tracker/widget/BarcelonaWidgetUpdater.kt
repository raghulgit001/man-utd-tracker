package com.manutd.tracker.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import com.manutd.tracker.MainActivity
import com.manutd.tracker.R
import com.manutd.tracker.data.BarcelonaFeed
import com.manutd.tracker.data.ClubRepository
import com.manutd.tracker.data.CrestResolver
import com.manutd.tracker.data.MatchStateMachine
import com.manutd.tracker.data.NewsTickerItem
import com.manutd.tracker.data.WidgetDisplayState
import com.manutd.tracker.data.WidgetMode
import com.manutd.tracker.data.WidgetPrefs
import com.manutd.tracker.data.WidgetSettings
import java.util.Locale

object BarcelonaWidgetUpdater {
    private const val TAG = "ManUtdWidgets"
    const val ACTION_WIDGET_REFRESH = "com.manutd.tracker.ACTION_WIDGET_REFRESH"
    const val EXTRA_MATCH_ID = "extra_match_id"

    private val NEWS_VIEW_IDS = intArrayOf(
        R.id.tv_news_item_0,
        R.id.tv_news_item_1,
        R.id.tv_news_item_2,
        R.id.tv_news_item_3
    )

    fun updateAll(context: Context): String? {
        return try {
            val appCtx = context.applicationContext ?: context
            val mgr = AppWidgetManager.getInstance(appCtx)

            val cardIds = mgr.getAppWidgetIds(ComponentName(appCtx, MatchCardWidgetProvider::class.java))
            val compactIds = mgr.getAppWidgetIds(ComponentName(appCtx, CompactBarWidgetProvider::class.java))
            val miniIds = mgr.getAppWidgetIds(ComponentName(appCtx, FormRankWidgetProvider::class.java))
            if (cardIds.isEmpty() && compactIds.isEmpty() && miniIds.isEmpty()) return null

            val feed = ClubRepository.loadFeed(appCtx)
            val settings = WidgetPrefs.loadWidgetSettings(appCtx)
            val now = System.currentTimeMillis()
            val state = MatchStateMachine.resolveWidgetState(feed.fixtures, now, settings.demoPhase)

            for (id in cardIds) {
                runCatching { updateMatchCard(appCtx, mgr, id, feed, state, settings, now) }
                    .onFailure { Log.e(TAG, "4x2 update failed $id", it) }
            }
            for (id in compactIds) {
                runCatching { updateCompactBar(appCtx, mgr, id, state, settings, now) }
                    .onFailure { Log.e(TAG, "4x1 update failed $id", it) }
            }
            for (id in miniIds) {
                runCatching { updateFormRank(appCtx, mgr, id, feed, state, settings, now) }
                    .onFailure { Log.e(TAG, "2x2 update failed $id", it) }
            }

            // Adaptive battery-friendly refresh interval (non-exact, never throws SecurityException)
            val nextRefreshMs = when (state?.mode) {
                WidgetMode.LIVE -> 60_000L
                WidgetMode.COUNTDOWN -> {
                    val rem = state.fixture.kickoffMillis - now
                    if (rem < 2 * 3_600_000L) 60_000L else if (rem < 24 * 3_600_000L) 5 * 60_000L else 15 * 60_000L
                }
                WidgetMode.RESULT_HOLD -> 15 * 60_000L
                null -> 30 * 60_000L
            }
            val transitionAt = state?.nextTransitionMillis ?: (now + nextRefreshMs)
            scheduleSafeRefresh(appCtx, minOf(transitionAt, now + nextRefreshMs))
            null
        } catch (e: Exception) {
            Log.e(TAG, "updateAll error", e)
            e.localizedMessage ?: e.javaClass.simpleName
        }
    }

    private fun bindTapIntent(context: Context, views: RemoteViews, requestCode: Int, targetMatchId: String) {
        val intent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = Uri.parse("manutd://match?id=$targetMatchId")
            putExtra(EXTRA_MATCH_ID, targetMatchId)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widget_root, pi)
    }

    private fun bindNewsTicker(
        context: Context,
        views: RemoteViews,
        items: List<NewsTickerItem>,
        show: Boolean,
        light: Boolean,
        baseRequestCode: Int,
        includeSource: Boolean
    ) {
        if (!show || items.isEmpty()) {
            views.setViewVisibility(R.id.vf_news_ticker, View.GONE)
            return
        }
        views.setViewVisibility(R.id.vf_news_ticker, View.VISIBLE)

        val newsColor = if (light) Color.parseColor("#0F172A") else Color.parseColor("#F8FAFC")
        val transferColor = if (light) Color.parseColor("#92400E") else Color.parseColor("#FDE047")

        NEWS_VIEW_IDS.forEachIndexed { idx, viewId ->
            val item = items[idx % items.size]
            val isTransfer = item.tag.equals("TRANSFER", ignoreCase = true)
            val prefix = if (isTransfer) "🔁 TRANSFER" else item.tag.uppercase(Locale.ENGLISH)
            val suffix = if (includeSource && item.source.isNotBlank()) " · ${item.source} ›" else " ›"
            views.setTextViewText(viewId, "$prefix · ${item.headline}$suffix")
            views.setTextColor(viewId, if (isTransfer) transferColor else newsColor)

            // Tapping this news/transfer slide opens its exact source page in browser
            val openUrlIntent = Intent(Intent.ACTION_VIEW, Uri.parse(item.url)).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            val pi = PendingIntent.getActivity(
                context,
                baseRequestCode + idx,
                openUrlIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(viewId, pi)
        }
    }


    private fun outcomeColor(outcome: String?, light: Boolean): Int = when (outcome?.uppercase(Locale.ENGLISH)) {
        "WIN", "W" -> if (light) Color.parseColor("#047857") else Color.parseColor("#4ADE80")
        "LOSS", "L" -> if (light) Color.parseColor("#B91C1C") else Color.parseColor("#F87171")
        "DRAW", "D" -> if (light) Color.parseColor("#475569") else Color.parseColor("#CBD5E1")
        else -> if (light) Color.parseColor("#0F172A") else Color.WHITE
    }

    private fun buildColoredFormText(streakText: String, form: List<String>, light: Boolean): CharSequence {
        val sb = android.text.SpannableStringBuilder()
        val labelColor = if (light) Color.parseColor("#334155") else Color.parseColor("#E2E8F0")
        val start = sb.length
        sb.append("$streakText · ")
        sb.setSpan(
            android.text.style.ForegroundColorSpan(labelColor),
            start, sb.length,
            android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        form.forEachIndexed { idx, code ->
            val cStart = sb.length
            sb.append(code.uppercase(Locale.ENGLISH))
            sb.setSpan(
                android.text.style.ForegroundColorSpan(outcomeColor(code, light)),
                cStart, sb.length,
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            if (idx < form.lastIndex) sb.append(" ")
        }
        return sb
    }

    private fun buildCompactCupSummary(feed: BarcelonaFeed): String {
        val uclShort = if (feed.uclPhase.equals("LEAGUE", ignoreCase = true)) {
            "UCL #${feed.uclPos}"
        } else {
            "UCL ${feed.uclWidgetText}"
        }
        val copaShort = "FA ${feed.cup1Status.substringBefore(" ·")}"
        val superShort = "EFL ${feed.cup2Status.substringBefore(" ·")}"
        return "$uclShort · $copaShort · $superShort"
    }

    private fun updateMatchCard(
        context: Context,
        mgr: AppWidgetManager,
        appWidgetId: Int,
        feed: BarcelonaFeed,
        state: WidgetDisplayState?,
        settings: WidgetSettings,
        now: Long
    ) {
        val views = RemoteViews(context.packageName, R.layout.widget_match_card)
        val light = WidgetBackgroundFactory.isLight(settings.tint)
        val primaryText = if (light) Color.parseColor("#0F172A") else Color.WHITE
        val secondaryText = if (light) Color.parseColor("#334155") else Color.parseColor("#E2E8F0")
        val accentGold = if (light) Color.parseColor("#B45309") else Color.parseColor("#FDE047")
        val winGreen = if (light) Color.parseColor("#047857") else Color.parseColor("#6EE7B7")
        val liveRed = if (light) Color.parseColor("#B91C1C") else Color.parseColor("#FCA5A5")

        val bg = WidgetBackgroundFactory.createGlassCardBitmap(
            widthPx = 900,
            heightPx = 440,
            cornerPx = 52f,
            opacityPercent = settings.opacityPercent,
            tint = settings.tint,
            context = context,
            stadiumResId = R.drawable.stadium_bg_wide,
            showStadium = settings.showStadiumBg
        )
        views.setImageViewBitmap(R.id.iv_widget_bg, bg)

        val targetId = state?.fixture?.detailId ?: "mun-sun"
        bindTapIntent(context, views, 1000 + appWidgetId, targetId)
        bindNewsTicker(
            context = context,
            views = views,
            items = feed.newsTicker,
            show = settings.showNewsTicker,
            light = light,
            baseRequestCode = 5000 + (appWidgetId * 10),
            includeSource = true
        )

        views.setTextColor(R.id.tv_competition, primaryText)
        views.setTextColor(R.id.tv_home_name, primaryText)
        views.setTextColor(R.id.tv_away_name, primaryText)
        views.setTextColor(R.id.tv_countdown_label, secondaryText)
        views.setTextColor(R.id.tv_venue, secondaryText)
        views.setTextViewText(R.id.tv_card_cups, buildCompactCupSummary(feed))
        views.setTextColor(R.id.tv_card_cups, secondaryText)

        if (state == null) {
            views.setTextViewText(R.id.tv_competition, "MAN UTD FC")
            views.setTextViewText(R.id.tv_countdown, "OPEN APP")
            views.setTextColor(R.id.tv_countdown, primaryText)
            mgr.updateAppWidget(appWidgetId, views)
            return
        }

        val f = state.fixture
        views.setTextViewText(R.id.tv_competition, f.comp.uppercase(Locale.ENGLISH))
        views.setTextViewText(R.id.tv_home_name, CrestResolver.shortName(f.home))
        views.setTextViewText(R.id.tv_away_name, CrestResolver.shortName(f.away))
        views.setImageViewResource(R.id.iv_home_crest, CrestResolver.resForTeam(f.home))
        views.setImageViewResource(R.id.iv_away_crest, CrestResolver.resForTeam(f.away))
        views.setViewVisibility(R.id.tv_venue, if (settings.showVenue && f.venue.isNotBlank()) View.VISIBLE else View.GONE)
        views.setTextViewText(R.id.tv_venue, f.venue)
        views.setTextViewText(R.id.tv_kickoff_ist, MatchStateMachine.formatIstKickoff(f.kickoffMillis, f.timeTbc))
        views.setTextColor(R.id.tv_kickoff_ist, accentGold)

        when (state.mode) {
            WidgetMode.COUNTDOWN -> {
                val rem = (f.kickoffMillis - now).coerceAtLeast(0L)
                views.setTextViewText(R.id.tv_status_pill, state.statusText)
                views.setTextColor(R.id.tv_status_pill, accentGold)
                views.setTextViewText(R.id.tv_countdown_label, "KICKOFF IN")
                views.setViewVisibility(R.id.tv_result_score, View.GONE)
                views.setViewVisibility(R.id.tv_scorers, View.GONE)
                views.setViewVisibility(R.id.progress_live, View.GONE)
                views.setViewVisibility(R.id.tv_countdown, View.VISIBLE)
                views.setTextColor(R.id.tv_countdown, primaryText)
                views.setTextViewText(R.id.tv_countdown, MatchStateMachine.formatCountdown(rem, settings.compactCountdown))
            }
            WidgetMode.LIVE -> {
                val liveMin = (state.liveMinute ?: 45).coerceIn(1, 120)
                views.setTextViewText(R.id.tv_status_pill, state.statusText)
                views.setTextColor(R.id.tv_status_pill, liveRed)
                views.setTextViewText(R.id.tv_countdown_label, "LIVE MATCH")
                views.setViewVisibility(R.id.tv_countdown, View.GONE)
                views.setViewVisibility(R.id.tv_result_score, View.VISIBLE)
                views.setTextColor(R.id.tv_result_score, primaryText)
                val liveScore = if (settings.spoilerBlur) "? – ?" else f.scoreText
                views.setTextViewText(R.id.tv_result_score, liveScore)
                views.setViewVisibility(R.id.progress_live, View.VISIBLE)
                views.setProgressBar(R.id.progress_live, 90, liveMin.coerceAtMost(90), false)
                views.setViewVisibility(R.id.tv_scorers, View.GONE)
            }
            WidgetMode.RESULT_HOLD -> {
                val hoursLeft = ((state.nextTransitionMillis - now) / 3_600_000L).coerceAtLeast(1L)
                views.setTextViewText(R.id.tv_status_pill, if (settings.spoilerBlur) "FT · HIDDEN" else state.statusText)
                val outColor4x2 = outcomeColor(f.clubOutcome, light)
                views.setTextColor(R.id.tv_status_pill, if (settings.spoilerBlur) accentGold else outColor4x2)
                views.setTextViewText(R.id.tv_countdown_label, "NEXT IN ~${hoursLeft}H")
                views.setViewVisibility(R.id.tv_countdown, View.GONE)
                views.setViewVisibility(R.id.progress_live, View.GONE)
                views.setViewVisibility(R.id.tv_result_score, View.VISIBLE)
                views.setTextColor(R.id.tv_result_score, if (settings.spoilerBlur) primaryText else outColor4x2)
                views.setTextViewText(R.id.tv_result_score, if (settings.spoilerBlur) "? – ?" else f.scoreText)
                val showSc = settings.showScorers && !settings.spoilerBlur && !f.scorers.isNullOrBlank()
                views.setViewVisibility(R.id.tv_scorers, if (showSc) View.VISIBLE else View.GONE)
                if (showSc) {
                    views.setTextViewText(R.id.tv_scorers, "⚽ ${f.scorers}")
                    views.setTextColor(R.id.tv_scorers, secondaryText)
                }
            }
        }

        mgr.updateAppWidget(appWidgetId, views)
    }

    private fun updateCompactBar(
        context: Context,
        mgr: AppWidgetManager,
        appWidgetId: Int,
        state: WidgetDisplayState?,
        settings: WidgetSettings,
        now: Long
    ) {
        val views = RemoteViews(context.packageName, R.layout.widget_compact_bar)
        val light = WidgetBackgroundFactory.isLight(settings.tint)
        val primaryText = if (light) Color.parseColor("#0F172A") else Color.WHITE
        val accentGold = if (light) Color.parseColor("#B45309") else Color.parseColor("#FDE047")
        val winGreen = if (light) Color.parseColor("#047857") else Color.parseColor("#6EE7B7")
        val liveRed = if (light) Color.parseColor("#B91C1C") else Color.parseColor("#FCA5A5")

        val bg = WidgetBackgroundFactory.createGlassCardBitmap(
            widthPx = 900,
            heightPx = 185,
            cornerPx = 42f,
            opacityPercent = settings.opacityPercent,
            tint = settings.tint,
            context = context,
            stadiumResId = R.drawable.stadium_bg_wide,
            showStadium = settings.showStadiumBg
        )
        views.setImageViewBitmap(R.id.iv_widget_bg, bg)

        val targetId = state?.fixture?.detailId ?: "mun-sun"
        bindTapIntent(context, views, 2000 + appWidgetId, targetId)

        if (state == null) {
            views.setTextViewText(R.id.tv_compact_title, "MAN UTD FC")
            views.setTextColor(R.id.tv_compact_title, primaryText)
            mgr.updateAppWidget(appWidgetId, views)
            return
        }

        val f = state.fixture
        val compShort = f.comp.substringBefore(" ·").uppercase(Locale.ENGLISH)
        views.setImageViewResource(R.id.iv_home_crest, CrestResolver.resForTeam(f.home))
        views.setImageViewResource(R.id.iv_away_crest, CrestResolver.resForTeam(f.away))
        views.setTextViewText(R.id.tv_compact_title, "${CrestResolver.compactName(f.home)} vs ${CrestResolver.compactName(f.away)}")
        views.setTextColor(R.id.tv_compact_title, primaryText)
        views.setTextViewText(R.id.tv_compact_sub, "$compShort · ${MatchStateMachine.formatIstKickoff(f.kickoffMillis, f.timeTbc)}")
        views.setTextColor(R.id.tv_compact_sub, accentGold)

        when (state.mode) {
            WidgetMode.COUNTDOWN -> {
                val rem = (f.kickoffMillis - now).coerceAtLeast(0L)
                views.setTextViewText(R.id.tv_compact_pill, "NEXT")
                views.setTextColor(R.id.tv_compact_pill, accentGold)
                views.setTextColor(R.id.tv_compact_value, primaryText)
                views.setTextViewText(R.id.tv_compact_value, MatchStateMachine.formatCountdown(rem, settings.compactCountdown))
            }
            WidgetMode.LIVE -> {
                views.setTextViewText(R.id.tv_compact_pill, state.statusText)
                views.setTextColor(R.id.tv_compact_pill, liveRed)
                views.setTextColor(R.id.tv_compact_value, liveRed)
                views.setTextViewText(R.id.tv_compact_value, if (settings.spoilerBlur) "LIVE" else f.scoreText)
            }
            WidgetMode.RESULT_HOLD -> {
                views.setTextViewText(R.id.tv_compact_pill, if (settings.spoilerBlur) "FT" else state.statusText)
                val outColor4x1 = outcomeColor(f.clubOutcome, light)
                views.setTextColor(R.id.tv_compact_pill, if (settings.spoilerBlur) accentGold else outColor4x1)
                views.setTextColor(R.id.tv_compact_value, if (settings.spoilerBlur) primaryText else outColor4x1)
                views.setTextViewText(R.id.tv_compact_value, if (settings.spoilerBlur) "? – ?" else f.scoreText)
            }
        }
        mgr.updateAppWidget(appWidgetId, views)
    }

    private fun updateFormRank(
        context: Context,
        mgr: AppWidgetManager,
        appWidgetId: Int,
        feed: BarcelonaFeed,
        state: WidgetDisplayState?,
        settings: WidgetSettings,
        now: Long
    ) {
        val views = RemoteViews(context.packageName, R.layout.widget_form_rank)
        val light = WidgetBackgroundFactory.isLight(settings.tint)
        val primaryText = if (light) Color.parseColor("#0F172A") else Color.WHITE
        val secondaryText = if (light) Color.parseColor("#334155") else Color.parseColor("#E2E8F0")
        val accentGold = if (light) Color.parseColor("#B45309") else Color.parseColor("#FDE047")
        val uclColor = if (light) Color.parseColor("#1D4ED8") else Color.parseColor("#60A5FA")
        val copaColor = if (light) Color.parseColor("#047857") else Color.parseColor("#34D399")
        val superColor = if (light) Color.parseColor("#BE123C") else Color.parseColor("#FB7185")

        val bg = WidgetBackgroundFactory.createGlassCardBitmap(
            widthPx = 540,
            heightPx = 680,
            cornerPx = 56f,
            opacityPercent = settings.opacityPercent,
            tint = settings.tint,
            context = context,
            stadiumResId = R.drawable.stadium_bg_tall,
            showStadium = settings.showStadiumBg
        )
        views.setImageViewBitmap(R.id.iv_widget_bg, bg)

        val targetId = state?.fixture?.detailId ?: "mun-sun"
        bindTapIntent(context, views, 3000 + appWidgetId, targetId)
        bindNewsTicker(
            context = context,
            views = views,
            items = feed.newsTicker,
            show = settings.showNewsTicker,
            light = light,
            baseRequestCode = 7000 + (appWidgetId * 10),
            includeSource = true
        )

        views.setImageViewResource(R.id.iv_mini_crest, R.drawable.crest_man_utd)
        views.setTextViewText(R.id.tv_mini_rank, "#${feed.leaguePos} PREMIER LG")
        views.setTextColor(R.id.tv_mini_rank, primaryText)
        views.setTextViewText(R.id.tv_mini_pts, "${feed.leaguePts} pts (${feed.leagueGap})")
        views.setTextColor(R.id.tv_mini_pts, accentGold)
        views.setTextViewText(R.id.tv_mini_streak, buildColoredFormText(feed.streakText, feed.leagueForm, light))

        // Dynamic UCL status: "#20 · 8 pts" in league phase -> auto-switches to knockout stage when done!
        views.setTextColor(R.id.tv_mini_ucl_label, uclColor)
        views.setTextViewText(R.id.tv_mini_ucl_val, feed.uclWidgetText)
        views.setTextColor(R.id.tv_mini_ucl_val, primaryText)

        // FA Cup & EFL Cup live status
        views.setTextColor(R.id.tv_mini_copa_label, copaColor)
        views.setTextViewText(R.id.tv_mini_copa_val, feed.cup1Status)
        views.setTextColor(R.id.tv_mini_copa_val, primaryText)

        views.setTextColor(R.id.tv_mini_super_label, superColor)
        views.setTextViewText(R.id.tv_mini_super_val, feed.cup2Status)
        views.setTextColor(R.id.tv_mini_super_val, primaryText)

        val nextText = state?.let {
            when (it.mode) {
                WidgetMode.COUNTDOWN -> "Next: ${CrestResolver.compactName(it.fixture.home)} vs ${CrestResolver.compactName(it.fixture.away)} · ${MatchStateMachine.formatCountdown(it.fixture.kickoffMillis - now, true)}"
                WidgetMode.LIVE -> "${it.statusText} · ${CrestResolver.compactName(it.fixture.home)} vs ${CrestResolver.compactName(it.fixture.away)}"
                WidgetMode.RESULT_HOLD -> if (settings.spoilerBlur) "FT · Tap to reveal" else "FT ${it.fixture.scoreText} · ${CrestResolver.compactName(it.fixture.away)}"
            }
        } ?: "Tap to open"
        views.setTextViewText(R.id.tv_mini_next, nextText)
        views.setTextColor(R.id.tv_mini_next, secondaryText)

        mgr.updateAppWidget(appWidgetId, views)
    }

    private fun scheduleSafeRefresh(context: Context, triggerAtMillis: Long) {
        try {
            val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val intent = Intent(context, MatchCardWidgetProvider::class.java).apply {
                action = ACTION_WIDGET_REFRESH
            }
            val pi = PendingIntent.getBroadcast(
                context,
                9001,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val safeTrigger = triggerAtMillis.coerceAtLeast(System.currentTimeMillis() + 30_000L)
            am.set(AlarmManager.RTC, safeTrigger, pi)
        } catch (e: Exception) {
            Log.w(TAG, "Safe refresh alarm skipped", e)
        }
    }

    fun requestPin(context: Context, providerClass: Class<*>): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val mgr = AppWidgetManager.getInstance(context)
                if (mgr.isRequestPinAppWidgetSupported) {
                    mgr.requestPinAppWidget(ComponentName(context, providerClass), null, null)
                } else false
            } else false
        } catch (e: Exception) {
            false
        }
    }
}
