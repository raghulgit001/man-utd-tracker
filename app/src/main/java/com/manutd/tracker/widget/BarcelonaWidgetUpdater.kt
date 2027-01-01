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
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import com.manutd.tracker.MainActivity
import com.manutd.tracker.R
import com.manutd.tracker.data.BarcelonaFeed
import com.manutd.tracker.data.ClubRepository
import com.manutd.tracker.data.CrestResolver
import com.manutd.tracker.data.FixtureItem
import com.manutd.tracker.data.MatchStateMachine
import com.manutd.tracker.data.NewsTickerItem
import com.manutd.tracker.data.TransferWindowManager
import com.manutd.tracker.data.TransferWindowPhase
import com.manutd.tracker.data.WidgetDisplayState
import com.manutd.tracker.data.WidgetMode
import com.manutd.tracker.data.WidgetPrefs
import com.manutd.tracker.data.WidgetSettings
import java.util.Locale

object BarcelonaWidgetUpdater {
    private const val TAG = "ManUtdWidgets"
    const val ACTION_WIDGET_REFRESH = "com.manutd.tracker.ACTION_WIDGET_REFRESH"
    const val ACTION_WIDGET_MANUAL_REFRESH = "com.manutd.tracker.ACTION_WIDGET_MANUAL_REFRESH"
    const val EXTRA_MATCH_ID = "extra_match_id"
    const val EXTRA_TAB = "extra_tab"
    const val EXTRA_NEWS_ID = "extra_news_id"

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
                runCatching { updateCompactBar(appCtx, mgr, id, feed, state, settings, now) }
                    .onFailure { Log.e(TAG, "4x1 update failed $id", it) }
            }
            for (id in miniIds) {
                runCatching { updateFormRank(appCtx, mgr, id, feed, state, settings, now) }
                    .onFailure { Log.e(TAG, "2x2 update failed $id", it) }
            }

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
            data = Uri.parse("man_utd2://match?id=$targetMatchId")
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

    private fun newsTabPendingIntent(context: Context, requestCode: Int, storyId: String?): PendingIntent {
        val uriStr = if (!storyId.isNullOrBlank()) {
            "man_utd2://news?id=${Uri.encode(storyId)}"
        } else {
            "man_utd2://news"
        }
        val intent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = Uri.parse(uriStr)
            putExtra(EXTRA_TAB, "news")
            if (!storyId.isNullOrBlank()) putExtra(EXTRA_NEWS_ID, storyId)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun pickTopJournalistItem(items: List<NewsTickerItem>, now: Long): NewsTickerItem? {
        return items.firstOrNull { it.isFreshBreaking(now) }
            ?: items.firstOrNull { it.tier == 1 }
            ?: items.firstOrNull()
    }

    private fun bindTier1Strip(
        context: Context,
        views: RemoteViews,
        containerId: Int,
        badgeId: Int,
        headlineId: Int,
        items: List<NewsTickerItem>,
        show: Boolean,
        light: Boolean,
        now: Long,
        requestCode: Int
    ) {
        val top = pickTopJournalistItem(items, now)
        if (!show || top == null) {
            views.setViewVisibility(containerId, View.GONE)
            return
        }
        views.setViewVisibility(containerId, View.VISIBLE)
        val badgeText = when {
            top.tier == 1 && top.journalist.isNotBlank() -> "TIER 1 · ${top.journalist.substringAfterLast(' ').uppercase(Locale.ENGLISH)}"
            top.tier == 1 -> "TIER 1"
            top.tier == 0 -> "CLUB"
            else -> top.tag.uppercase(Locale.ENGLISH)
        }
        views.setTextViewText(badgeId, badgeText)
        views.setTextViewText(headlineId, "${top.headline} ›")
        views.setTextColor(headlineId, if (light) Color.parseColor("#0F172A") else Color.parseColor("#F8FAFC"))
        views.setOnClickPendingIntent(containerId, newsTabPendingIntent(context, requestCode, top.id))
    }

    private fun bindTransferWindowStrip(
        context: Context,
        views: RemoteViews,
        feed: BarcelonaFeed,
        settings: WidgetSettings,
        now: Long,
        requestCode: Int,
        includeCountdownColumn: Boolean
    ) {
        val twState = TransferWindowManager.resolve(feed.transferWindows, now, settings.transferWindowDemo)
        if (!settings.showTransferWindow || !twState.showOnWidget) {
            views.setViewVisibility(R.id.ll_tw_strip, View.GONE)
            return
        }
        views.setViewVisibility(R.id.ll_tw_strip, View.VISIBLE)
        val (bgRes, badgeColor, valueColor, badgeLabel, midText, rightText) = when (twState.phase) {
            TransferWindowPhase.OPENS_SOON -> TwUi(
                R.drawable.tw_amber_bg,
                Color.parseColor("#FCD34D"),
                Color.parseColor("#FDE68A"),
                twState.window.name.uppercase(Locale.ENGLISH),
                "Opens ${TransferWindowManager.formatIstShort(twState.window.opensAtMillis)}",
                "OPENS IN ${TransferWindowManager.formatHoursMinutes(twState.remainingMillis)}"
            )
            TransferWindowPhase.OPEN -> TwUi(
                R.drawable.tw_green_bg,
                Color.parseColor("#6EE7B7"),
                Color.parseColor("#A7F3D0"),
                "${twState.window.name.uppercase(Locale.ENGLISH)} · OPEN",
                "Closes ${TransferWindowManager.formatIstShort(twState.window.closesAtMillis)}",
                TransferWindowManager.formatDaysOrHours(twState.remainingMillis) + " left"
            )
            TransferWindowPhase.ENDING_SOON -> TwUi(
                R.drawable.tw_red_bg,
                Color.parseColor("#FCA5A5"),
                Color.parseColor("#FECACA"),
                "FINAL 100H",
                "Closes ${TransferWindowManager.formatIstShort(twState.window.closesAtMillis)}",
                "ENDING IN ${TransferWindowManager.formatHoursMinutes(twState.remainingMillis)}"
            )
            TransferWindowPhase.HIDDEN -> return
        }
        views.setInt(R.id.ll_tw_strip, "setBackgroundResource", bgRes)
        views.setTextViewText(R.id.tv_tw_badge, badgeLabel)
        views.setTextColor(R.id.tv_tw_badge, badgeColor)
        if (includeCountdownColumn) {
            views.setTextViewText(R.id.tv_tw_text, midText)
            views.setTextViewText(R.id.tv_tw_countdown, rightText)
            views.setTextColor(R.id.tv_tw_countdown, valueColor)
        } else {
            views.setTextViewText(R.id.tv_tw_text, rightText)
            views.setTextColor(R.id.tv_tw_text, valueColor)
        }
        views.setOnClickPendingIntent(R.id.ll_tw_strip, newsTabPendingIntent(context, requestCode, null))
    }

    private data class TwUi(
        val bgRes: Int,
        val badgeColor: Int,
        val valueColor: Int,
        val badgeLabel: String,
        val midText: String,
        val rightText: String
    )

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

        val scrollItems = if (items.size > 4) items.drop(1) else items
        val newsColor = if (light) Color.parseColor("#0F172A") else Color.parseColor("#E2E8F0")
        val transferColor = if (light) Color.parseColor("#92400E") else Color.parseColor("#FDE047")

        NEWS_VIEW_IDS.forEachIndexed { idx, viewId ->
            val item = scrollItems[idx % scrollItems.size]
            val isTransfer = item.tag.equals("TRANSFER", ignoreCase = true)
            val prefix = if (isTransfer) "TRANSFER" else item.tag.uppercase(Locale.ENGLISH)
            val src = if (includeSource && item.source.isNotBlank()) " · ${item.source}" else ""
            views.setTextViewText(viewId, "$prefix · ${item.headline}$src ›")
            views.setTextColor(viewId, if (isTransfer) transferColor else newsColor)
            views.setOnClickPendingIntent(viewId, newsTabPendingIntent(context, baseRequestCode + idx, item.id))
        }
    }

    private fun outcomeColor(outcome: String?, light: Boolean): Int = when (outcome?.uppercase(Locale.ENGLISH)) {
        "WIN", "W" -> if (light) Color.parseColor("#047857") else Color.parseColor("#4ADE80")
        "LOSS", "L" -> if (light) Color.parseColor("#B91C1C") else Color.parseColor("#F87171")
        "DRAW", "D" -> if (light) Color.parseColor("#475569") else Color.parseColor("#CBD5E1")
        else -> if (light) Color.parseColor("#0F172A") else Color.WHITE
    }

    private fun buildColoredFormText(prefixText: String, form: List<String>, light: Boolean): CharSequence {
        val sb = SpannableStringBuilder()
        val labelColor = if (light) Color.parseColor("#334155") else Color.parseColor("#E2E8F0")
        val start = sb.length
        sb.append("$prefixText · ")
        sb.setSpan(ForegroundColorSpan(labelColor), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        form.forEachIndexed { idx, code ->
            val cStart = sb.length
            sb.append(code.uppercase(Locale.ENGLISH))
            sb.setSpan(ForegroundColorSpan(outcomeColor(code, light)), cStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (idx < form.lastIndex) sb.append(" ")
        }
        return sb
    }

    private fun shortBroadcaster(feed: BarcelonaFeed, comp: String): String {
        val raw = feed.broadcastIndia[comp] ?: return ""
        return raw.substringBefore(" (").substringBefore(" ·").trim()
    }

    private fun splitHeroEvents(feed: BarcelonaFeed, fixture: FixtureItem): Pair<String, String> {
        val detail = feed.matches[fixture.id]
        if (detail != null) {
            val evs = detail.events
                .filter { it.type == "goal" || it.type == "red" }
                .sortedBy { it.min }
            if (evs.isNotEmpty()) {
                val left = evs.filter { it.team.equals("home", true) }
                    .joinToString("\n") { e ->
                        val icon = if (e.type == "red") "🟥" else "⚽"
                        val clk = e.clockLabel ?: "${e.min}'"
                        "$icon ${e.player.substringAfterLast(' ')} $clk"
                    }
                val right = evs.filter { !it.team.equals("home", true) }
                    .joinToString("\n") { e ->
                        val icon = if (e.type == "red") "🟥" else "⚽"
                        val clk = e.clockLabel ?: "${e.min}'"
                        "$clk ${e.player.substringAfterLast(' ')} $icon"
                    }
                return left to right
            }
        }
        val fallback = fixture.scorers?.takeIf { it.isNotBlank() }?.let { "⚽ $it" } ?: ""
        return fallback to ""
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

        val targetId = state?.fixture?.id ?: state?.fixture?.detailId ?: ""
        bindTapIntent(context, views, 1000 + appWidgetId, targetId)
        bindTier1Strip(
            context = context,
            views = views,
            containerId = R.id.ll_tier1_news,
            badgeId = R.id.tv_tier1_badge,
            headlineId = R.id.tv_tier1_headline,
            items = feed.newsTicker,
            show = settings.showNewsTicker,
            light = light,
            now = now,
            requestCode = 4000 + appWidgetId
        )
        bindTransferWindowStrip(context, views, feed, settings, now, 4500 + appWidgetId, includeCountdownColumn = true)
        bindNewsTicker(
            context = context,
            views = views,
            items = feed.newsTicker,
            show = settings.showNewsTicker,
            light = light,
            baseRequestCode = 5000 + (appWidgetId * 10),
            includeSource = true
        )

        views.setTextViewText(R.id.tv_competition, "#${feed.leaguePos} PREMIER LG")
        views.setTextColor(R.id.tv_competition, primaryText)
        views.setTextViewText(R.id.tv_card_pts, "${feed.leaguePts} pts (${feed.leagueGap})")
        views.setTextColor(R.id.tv_card_pts, accentGold)
        views.setTextViewText(R.id.tv_card_form, buildColoredFormText(feed.streakText, feed.leagueForm, light))
        views.setImageViewResource(R.id.iv_card_corner_crest, R.drawable.crest_man_utd)
        views.setOnClickPendingIntent(
            R.id.iv_card_corner_crest,
            PendingIntent.getBroadcast(
                context,
                9100 + appWidgetId,
                Intent(context, MatchCardWidgetProvider::class.java).apply { action = ACTION_WIDGET_MANUAL_REFRESH },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        )

        // Active competition pills (exited competitions auto-hidden 24h after elimination!)
        val showUcl = feed.isCompVisibleInWidget(feed.uclExitedAtUtc, now)
        val showCup1 = feed.isCompVisibleInWidget(feed.cup1ExitedAtUtc, now)
        val showCup2 = feed.isCompVisibleInWidget(feed.cup2ExitedAtUtc, now)
        views.setViewVisibility(R.id.tv_pill_ucl, if (showUcl) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.tv_pill_copa, if (showCup1) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.tv_pill_super, if (showCup2) View.VISIBLE else View.GONE)
        if (showUcl) views.setTextViewText(R.id.tv_pill_ucl, if (feed.uclPhase.equals("LEAGUE", true)) "UCL #${feed.uclPos}" else "UCL ${feed.uclWidgetText}")
        if (showCup1) views.setTextViewText(R.id.tv_pill_copa, "FA ${feed.cup1Status.substringBefore(" ·")}")
        if (showCup2) views.setTextViewText(R.id.tv_pill_super, "EFL ${feed.cup2Status.substringBefore(" ·")}")

        views.setTextColor(R.id.tv_home_name, primaryText)
        views.setTextColor(R.id.tv_away_name, primaryText)
        views.setTextColor(R.id.tv_countdown_label, secondaryText)
        views.setTextColor(R.id.tv_venue, secondaryText)

        if (state == null) {
            views.setTextViewText(R.id.tv_countdown, "OPEN APP")
            views.setTextColor(R.id.tv_countdown, primaryText)
            mgr.updateAppWidget(appWidgetId, views)
            return
        }

        val f = state.fixture
        val tvShort = shortBroadcaster(feed, f.comp)
        val venueLine = listOfNotNull(
            f.venue.takeIf { settings.showVenue && it.isNotBlank() },
            tvShort.takeIf { it.isNotBlank() }
        ).joinToString(" · ")

        views.setTextViewText(R.id.tv_home_name, CrestResolver.shortName(f.home))
        views.setTextViewText(R.id.tv_away_name, CrestResolver.shortName(f.away))
        views.setImageViewResource(R.id.iv_home_crest, CrestResolver.resForTeam(f.home))
        views.setImageViewResource(R.id.iv_away_crest, CrestResolver.resForTeam(f.away))
        views.setViewVisibility(R.id.tv_venue, if (venueLine.isNotBlank()) View.VISIBLE else View.GONE)
        views.setTextViewText(R.id.tv_venue, venueLine)
        views.setTextViewText(R.id.tv_kickoff_ist, MatchStateMachine.formatIstKickoff(f.kickoffMillis, f.timeTbc))
        views.setTextColor(R.id.tv_kickoff_ist, accentGold)

        when (state.mode) {
            WidgetMode.COUNTDOWN -> {
                val rem = (f.kickoffMillis - now).coerceAtLeast(0L)
                views.setTextViewText(R.id.tv_status_pill, "${f.comp.uppercase(Locale.ENGLISH)} · ${state.statusText}")
                views.setTextColor(R.id.tv_status_pill, accentGold)
                views.setTextViewText(R.id.tv_countdown_label, "KICKOFF IN")
                views.setViewVisibility(R.id.tv_result_score, View.GONE)
                views.setViewVisibility(R.id.ll_scorers_split, View.GONE)
                views.setViewVisibility(R.id.progress_live, View.GONE)
                views.setViewVisibility(R.id.tv_countdown, View.VISIBLE)
                views.setTextColor(R.id.tv_countdown, primaryText)
                views.setTextViewText(R.id.tv_countdown, MatchStateMachine.formatCountdown(rem, settings.compactCountdown))
            }
            WidgetMode.LIVE -> {
                val liveMin = state.liveMinute?.coerceIn(1, 120)
                views.setTextViewText(R.id.tv_status_pill, state.statusText)
                views.setTextColor(R.id.tv_status_pill, liveRed)
                views.setTextViewText(R.id.tv_countdown_label, f.comp.uppercase(Locale.ENGLISH))
                views.setViewVisibility(R.id.tv_countdown, View.GONE)
                views.setViewVisibility(R.id.tv_result_score, View.VISIBLE)
                views.setTextColor(R.id.tv_result_score, primaryText)
                val liveScore = if (f.hs != null && f.`as` != null) f.scoreText else "LIVE"
                views.setTextViewText(R.id.tv_result_score, if (settings.spoilerBlur) "? – ?" else liveScore)
                if (liveMin != null) {
                    views.setViewVisibility(R.id.progress_live, View.VISIBLE)
                    views.setProgressBar(R.id.progress_live, 90, liveMin.coerceAtMost(90), false)
                } else {
                    views.setViewVisibility(R.id.progress_live, View.GONE)
                }
                val (leftEv, rightEv) = splitHeroEvents(feed, f)
                val showSc = settings.showScorers && !settings.spoilerBlur && (leftEv.isNotBlank() || rightEv.isNotBlank())
                views.setViewVisibility(R.id.ll_scorers_split, if (showSc) View.VISIBLE else View.GONE)
                if (showSc) {
                    views.setTextViewText(R.id.tv_scorers_home, leftEv)
                    views.setTextViewText(R.id.tv_scorers_away, rightEv)
                    views.setTextColor(R.id.tv_scorers_home, secondaryText)
                    views.setTextColor(R.id.tv_scorers_away, secondaryText)
                }
            }
            WidgetMode.RESULT_HOLD -> {
                val hoursLeft = ((state.nextTransitionMillis - now) / 3_600_000L).coerceAtLeast(1L)
                val outColor4x2 = outcomeColor(f.clubOutcome, light)
                views.setTextViewText(R.id.tv_status_pill, if (settings.spoilerBlur) "FT · HIDDEN" else "${state.statusText} (${hoursLeft}h)")
                views.setTextColor(R.id.tv_status_pill, if (settings.spoilerBlur) accentGold else outColor4x2)
                views.setTextViewText(R.id.tv_countdown_label, "NEXT MATCH IN ~${hoursLeft}H")
                views.setViewVisibility(R.id.tv_countdown, View.GONE)
                views.setViewVisibility(R.id.progress_live, View.GONE)
                views.setViewVisibility(R.id.tv_result_score, View.VISIBLE)
                views.setTextColor(R.id.tv_result_score, if (settings.spoilerBlur) primaryText else outColor4x2)
                views.setTextViewText(R.id.tv_result_score, if (settings.spoilerBlur) "? – ?" else f.scoreText)

                val (leftEv, rightEv) = splitHeroEvents(feed, f)
                val showSc = settings.showScorers && !settings.spoilerBlur && (leftEv.isNotBlank() || rightEv.isNotBlank())
                views.setViewVisibility(R.id.ll_scorers_split, if (showSc) View.VISIBLE else View.GONE)
                if (showSc) {
                    views.setTextViewText(R.id.tv_scorers_home, leftEv)
                    views.setTextViewText(R.id.tv_scorers_away, rightEv)
                    views.setTextColor(R.id.tv_scorers_home, secondaryText)
                    views.setTextColor(R.id.tv_scorers_away, secondaryText)
                }
            }
        }

        mgr.updateAppWidget(appWidgetId, views)
    }

    private fun updateCompactBar(
        context: Context,
        mgr: AppWidgetManager,
        appWidgetId: Int,
        feed: BarcelonaFeed,
        state: WidgetDisplayState?,
        settings: WidgetSettings,
        now: Long
    ) {
        val views = RemoteViews(context.packageName, R.layout.widget_compact_bar)
        val light = WidgetBackgroundFactory.isLight(settings.tint)
        val primaryText = if (light) Color.parseColor("#0F172A") else Color.WHITE
        val accentGold = if (light) Color.parseColor("#B45309") else Color.parseColor("#FDE047")
        val liveRed = if (light) Color.parseColor("#B91C1C") else Color.parseColor("#FCA5A5")

        val bg = WidgetBackgroundFactory.createGlassCardBitmap(
            widthPx = 900,
            heightPx = 195,
            cornerPx = 42f,
            opacityPercent = settings.opacityPercent,
            tint = settings.tint,
            context = context,
            stadiumResId = R.drawable.stadium_bg_wide,
            showStadium = settings.showStadiumBg
        )
        views.setImageViewBitmap(R.id.iv_widget_bg, bg)

        val targetId = state?.fixture?.id ?: state?.fixture?.detailId ?: ""
        bindTapIntent(context, views, 2000 + appWidgetId, targetId)

        // Slim bottom strip: Rank + Form | Optional Transfer Window pill | Tier 1 Journalist link -> News tab
        val twCompact = TransferWindowManager.resolve(feed.transferWindows, now, settings.transferWindowDemo)
        if (settings.showTransferWindow && twCompact.showOnWidget) {
            views.setViewVisibility(R.id.tv_compact_tw, View.VISIBLE)
            val (cBg, cColor, cText) = when (twCompact.phase) {
                TransferWindowPhase.OPENS_SOON -> Triple(R.drawable.tw_amber_bg, Color.parseColor("#FCD34D"), "OPENS ${TransferWindowManager.formatHoursMinutes(twCompact.remainingMillis)}")
                TransferWindowPhase.OPEN -> Triple(R.drawable.tw_green_bg, Color.parseColor("#6EE7B7"), "OPEN ${TransferWindowManager.formatDaysOrHours(twCompact.remainingMillis)}")
                TransferWindowPhase.ENDING_SOON -> Triple(R.drawable.tw_red_bg, Color.parseColor("#FCA5A5"), "END ${TransferWindowManager.formatHoursMinutes(twCompact.remainingMillis)}")
                TransferWindowPhase.HIDDEN -> Triple(R.drawable.tw_amber_bg, Color.WHITE, "")
            }
            views.setInt(R.id.tv_compact_tw, "setBackgroundResource", cBg)
            views.setTextColor(R.id.tv_compact_tw, cColor)
            views.setTextViewText(R.id.tv_compact_tw, cText)
            views.setOnClickPendingIntent(R.id.tv_compact_tw, newsTabPendingIntent(context, 6500 + appWidgetId, null))
        } else {
            views.setViewVisibility(R.id.tv_compact_tw, View.GONE)
        }
        views.setTextViewText(R.id.tv_compact_form, buildColoredFormText("#${feed.leaguePos} · ${feed.leaguePts}pts", feed.leagueForm, light))
        val topNews = pickTopJournalistItem(feed.newsTicker, now)
        if (settings.showNewsTicker && topNews != null) {
            views.setViewVisibility(R.id.tv_compact_news, View.VISIBLE)
            val prefix = if (topNews.tier == 1 && topNews.journalist.isNotBlank()) {
                "TIER 1 · ${topNews.journalist.substringAfterLast(' ')}"
            } else topNews.tag
            views.setTextViewText(R.id.tv_compact_news, "$prefix: ${topNews.headline} ›")
            views.setTextColor(R.id.tv_compact_news, accentGold)
            views.setOnClickPendingIntent(R.id.ll_compact_bottom, newsTabPendingIntent(context, 6000 + appWidgetId, topNews.id))
        } else {
            views.setViewVisibility(R.id.tv_compact_news, View.GONE)
        }

        if (state == null) {
            views.setTextViewText(R.id.tv_compact_title, "MAN UTD FC")
            views.setTextColor(R.id.tv_compact_title, primaryText)
            mgr.updateAppWidget(appWidgetId, views)
            return
        }

        val f = state.fixture
        val compShort = f.comp.substringBefore(" ·").uppercase(Locale.ENGLISH)
        val tvShort = shortBroadcaster(feed, f.comp)
        val subText = listOfNotNull(
            compShort,
            MatchStateMachine.formatIstKickoff(f.kickoffMillis, f.timeTbc),
            tvShort.takeIf { it.isNotBlank() }
        ).joinToString(" · ")

        views.setImageViewResource(R.id.iv_home_crest, CrestResolver.resForTeam(f.home))
        views.setImageViewResource(R.id.iv_away_crest, CrestResolver.resForTeam(f.away))
        views.setTextViewText(R.id.tv_compact_title, "${CrestResolver.compactName(f.home)} vs ${CrestResolver.compactName(f.away)}")
        views.setTextColor(R.id.tv_compact_title, primaryText)
        views.setTextViewText(R.id.tv_compact_sub, subText)
        views.setTextColor(R.id.tv_compact_sub, accentGold)

        when (state.mode) {
            WidgetMode.COUNTDOWN -> {
                val rem = (f.kickoffMillis - now).coerceAtLeast(0L)
                views.setTextViewText(R.id.tv_compact_pill, "NEXT")
                views.setTextColor(R.id.tv_compact_pill, Color.parseColor("#0F172A"))
                views.setTextColor(R.id.tv_compact_value, primaryText)
                views.setTextViewText(R.id.tv_compact_value, MatchStateMachine.formatCountdown(rem, settings.compactCountdown))
            }
            WidgetMode.LIVE -> {
                views.setTextViewText(R.id.tv_compact_pill, state.statusText)
                views.setTextColor(R.id.tv_compact_pill, Color.parseColor("#0F172A"))
                views.setTextColor(R.id.tv_compact_value, liveRed)
                val liveScore = if (f.hs != null && f.`as` != null) f.scoreText else "LIVE"
                views.setTextViewText(R.id.tv_compact_value, if (settings.spoilerBlur) "LIVE" else liveScore)
            }
            WidgetMode.RESULT_HOLD -> {
                views.setTextViewText(R.id.tv_compact_pill, if (settings.spoilerBlur) "FT" else state.statusText)
                val outColor4x1 = outcomeColor(f.clubOutcome, light)
                views.setTextColor(R.id.tv_compact_pill, Color.parseColor("#0F172A"))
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
        val liveRed = if (light) Color.parseColor("#B91C1C") else Color.parseColor("#FCA5A5")

        val bg = WidgetBackgroundFactory.createGlassCardBitmap(
            widthPx = 540,
            heightPx = 700,
            cornerPx = 56f,
            opacityPercent = settings.opacityPercent,
            tint = settings.tint,
            context = context,
            stadiumResId = R.drawable.stadium_bg_tall,
            showStadium = settings.showStadiumBg
        )
        views.setImageViewBitmap(R.id.iv_widget_bg, bg)

        val targetId = state?.fixture?.id ?: state?.fixture?.detailId ?: ""
        bindTapIntent(context, views, 3000 + appWidgetId, targetId)
        bindTier1Strip(
            context = context,
            views = views,
            containerId = R.id.ll_tier1_news,
            badgeId = R.id.tv_tier1_badge,
            headlineId = R.id.tv_tier1_headline,
            items = feed.newsTicker,
            show = settings.showNewsTicker,
            light = light,
            now = now,
            requestCode = 7000 + appWidgetId
        )
        bindTransferWindowStrip(context, views, feed, settings, now, 7500 + appWidgetId, includeCountdownColumn = false)

        views.setImageViewResource(R.id.iv_mini_crest, R.drawable.crest_man_utd)
        views.setOnClickPendingIntent(
            R.id.iv_mini_crest,
            PendingIntent.getBroadcast(
                context,
                9200 + appWidgetId,
                Intent(context, FormRankWidgetProvider::class.java).apply { action = ACTION_WIDGET_MANUAL_REFRESH },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        )
        views.setTextViewText(R.id.tv_mini_rank, "#${feed.leaguePos} PREMIER LG")
        views.setTextColor(R.id.tv_mini_rank, primaryText)
        views.setTextViewText(R.id.tv_mini_pts, "${feed.leaguePts} pts (${feed.leagueGap})")
        views.setTextColor(R.id.tv_mini_pts, accentGold)
        views.setTextViewText(R.id.tv_mini_streak, buildColoredFormText(feed.streakText, feed.leagueForm, light))

        if (state != null) {
            val f = state.fixture
            val compShort = f.comp.substringBefore(" ·").uppercase(Locale.ENGLISH)
            val tvShort = shortBroadcaster(feed, f.comp)
            views.setImageViewResource(R.id.iv_mini_home_crest, CrestResolver.resForTeam(f.home))
            views.setImageViewResource(R.id.iv_mini_away_crest, CrestResolver.resForTeam(f.away))
            views.setTextViewText(R.id.tv_mini_home_name, CrestResolver.compactName(f.home))
            views.setTextViewText(R.id.tv_mini_away_name, CrestResolver.compactName(f.away))
            views.setTextColor(R.id.tv_mini_home_name, primaryText)
            views.setTextColor(R.id.tv_mini_away_name, primaryText)
            views.setTextViewText(R.id.tv_mini_ist, MatchStateMachine.formatIstKickoff(f.kickoffMillis, f.timeTbc))
            views.setTextColor(R.id.tv_mini_ist, accentGold)
            val venueLine = listOfNotNull(
                f.venue.takeIf { settings.showVenue && it.isNotBlank() },
                tvShort.takeIf { it.isNotBlank() }
            ).joinToString(" · ")
            views.setTextViewText(R.id.tv_mini_venue, venueLine)
            views.setTextColor(R.id.tv_mini_venue, secondaryText)

            when (state.mode) {
                WidgetMode.COUNTDOWN -> {
                    val rem = (f.kickoffMillis - now).coerceAtLeast(0L)
                    views.setTextViewText(R.id.tv_mini_match_pill, "$compShort · NEXT")
                    views.setTextViewText(R.id.tv_mini_cd_label, "KICKOFF IN")
                    views.setTextViewText(R.id.tv_mini_next_value, MatchStateMachine.formatCountdown(rem, settings.compactCountdown))
                    views.setTextColor(R.id.tv_mini_next_value, primaryText)
                    views.setViewVisibility(R.id.tv_mini_scorers, View.GONE)
                }
                WidgetMode.LIVE -> {
                    views.setTextViewText(R.id.tv_mini_match_pill, "$compShort · ${state.statusText}")
                    views.setTextViewText(R.id.tv_mini_cd_label, "LIVE SCORE")
                    val liveScore = if (f.hs != null && f.`as` != null) f.scoreText else "LIVE"
                    views.setTextViewText(R.id.tv_mini_next_value, if (settings.spoilerBlur) "? – ?" else liveScore)
                    views.setTextColor(R.id.tv_mini_next_value, liveRed)
                    val (lEv, rEv) = splitHeroEvents(feed, f)
                    val combined = listOf(lEv.replace("\n", " · "), rEv.replace("\n", " · ")).filter { it.isNotBlank() }.joinToString(" | ")
                    val showSc = settings.showScorers && !settings.spoilerBlur && combined.isNotBlank()
                    views.setViewVisibility(R.id.tv_mini_scorers, if (showSc) View.VISIBLE else View.GONE)
                    if (showSc) views.setTextViewText(R.id.tv_mini_scorers, combined)
                }
                WidgetMode.RESULT_HOLD -> {
                    val outColor = outcomeColor(f.clubOutcome, light)
                    val hrs = ((state.nextTransitionMillis - now) / 3_600_000L).coerceAtLeast(1L)
                    views.setTextViewText(R.id.tv_mini_match_pill, if (settings.spoilerBlur) "FT" else "${state.statusText} · ${hrs}h")
                    views.setTextViewText(R.id.tv_mini_cd_label, "FINAL SCORE")
                    views.setTextViewText(R.id.tv_mini_next_value, if (settings.spoilerBlur) "? – ?" else f.scoreText)
                    views.setTextColor(R.id.tv_mini_next_value, if (settings.spoilerBlur) primaryText else outColor)
                    val (lEv, rEv) = splitHeroEvents(feed, f)
                    val combined = listOf(lEv.replace("\n", " · "), rEv.replace("\n", " · ")).filter { it.isNotBlank() }.joinToString(" | ")
                    val showSc = settings.showScorers && !settings.spoilerBlur && combined.isNotBlank()
                    views.setViewVisibility(R.id.tv_mini_scorers, if (showSc) View.VISIBLE else View.GONE)
                    if (showSc) views.setTextViewText(R.id.tv_mini_scorers, combined)
                }
            }
        }

        // ZONE 3: Active Competition Rows (automatically hidden 24h after exit!)
        val showUcl = feed.isCompVisibleInWidget(feed.uclExitedAtUtc, now)
        val showCup1 = feed.isCompVisibleInWidget(feed.cup1ExitedAtUtc, now)
        val showCup2 = feed.isCompVisibleInWidget(feed.cup2ExitedAtUtc, now)
        views.setViewVisibility(R.id.ll_mini_ucl, if (showUcl) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.ll_mini_copa, if (showCup1) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.ll_mini_super, if (showCup2) View.VISIBLE else View.GONE)
        if (showUcl) {
            views.setTextViewText(R.id.tv_mini_ucl_val, feed.uclWidgetText)
            views.setTextColor(R.id.tv_mini_ucl_val, primaryText)
        }
        if (showCup1) {
            views.setTextViewText(R.id.tv_mini_copa_val, feed.cup1Status)
            views.setTextColor(R.id.tv_mini_copa_val, primaryText)
        }
        if (showCup2) {
            views.setTextViewText(R.id.tv_mini_super_val, feed.cup2Status)
            views.setTextColor(R.id.tv_mini_super_val, primaryText)
        }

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
