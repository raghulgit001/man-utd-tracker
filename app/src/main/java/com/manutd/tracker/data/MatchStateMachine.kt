package com.manutd.tracker.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object MatchStateMachine {
    const val DEFAULT_MATCH_DURATION_MS = 2L * 60L * 60L * 1000L
    const val HOLD_AFTER_FT_MS = 24L * 60L * 60L * 1000L

    val LIVE_CODES = setOf("1H", "HT", "2H", "ET", "PEN", "LIVE")
    val FINISHED_CODES = setOf("FT", "AET", "PEN_FT")
    val SKIP_CODES = setOf("POSTP", "CANC", "ABD")

    fun resolveActiveMatchId(
        fixtures: List<FixtureItem>,
        nowMillis: Long,
        availableMatchIds: Set<String>,
        fallbackId: String
    ): String {
        val state = resolveWidgetState(fixtures, nowMillis, DemoPhase.REAL) ?: return fallbackId
        val f = state.fixture
        return when {
            availableMatchIds.contains(f.id) -> f.id
            f.detailId != null && availableMatchIds.contains(f.detailId) -> f.detailId
            else -> fallbackId
        }
    }

    fun parseUtcIso(iso: String?): Long? {
        if (iso.isNullOrBlank()) return null
        return try {
            val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            fmt.parse(iso)?.time
        } catch (e: Exception) {
            null
        }
    }

    fun formatIstKickoff(millis: Long, timeTbc: Boolean = false): String {
        val pattern = if (timeTbc) "EEE, dd MMM · 'Time TBC'" else "EEE, dd MMM · h:mm a 'IST'"
        val fmt = SimpleDateFormat(pattern, Locale.ENGLISH).apply {
            timeZone = TimeZone.getTimeZone("Asia/Kolkata")
        }
        return fmt.format(Date(millis))
    }

    fun formatIstClock(millis: Long): String {
        val fmt = SimpleDateFormat("hh:mm:ss a", Locale.ENGLISH).apply {
            timeZone = TimeZone.getTimeZone("Asia/Kolkata")
        }
        return fmt.format(Date(millis)).uppercase(Locale.ENGLISH)
    }

    fun formatCountdown(remainingMillis: Long, compact: Boolean = false): String {
        if (remainingMillis <= 0L) return "SOON"
        val totalMinutes = (remainingMillis + 59_999L) / 60_000L
        val days = totalMinutes / (24L * 60L)
        val hours = (totalMinutes % (24L * 60L)) / 60L
        val mins = totalMinutes % 60L
        return when {
            compact && days > 0 -> String.format(Locale.ENGLISH, "%dd %dh", days, hours)
            days > 0 -> String.format(Locale.ENGLISH, "%dd %02dh %02dm", days, hours, mins)
            hours > 0 -> String.format(Locale.ENGLISH, "%dh %02dm", hours, mins)
            else -> String.format(Locale.ENGLISH, "%dm left", mins.coerceAtLeast(1L))
        }
    }

    fun formatCountdownWithSeconds(remainingMillis: Long): String {
        if (remainingMillis <= 0L) return "00:00:00"
        val totalSec = remainingMillis / 1000L
        val d = totalSec / 86400L
        val h = (totalSec % 86400L) / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return if (d > 0) {
            String.format(Locale.ENGLISH, "%dd %02d:%02d:%02d", d, h, m, s)
        } else {
            String.format(Locale.ENGLISH, "%02d:%02d:%02d", h, m, s)
        }
    }

    /**
     * Resolves the active widget display state:
     * 1. Supports DemoPhase overrides from the in-app Widget Lab.
     * 2. Uses explicit match status codes (1H/HT/2H/ET/PEN, FT/AET/PEN_FT, POSTP/CANC)
     *    and exact referee clock strings from ESPN (e.g. "45'+3'", "46'", "90'+7'").
     * 3. Never fabricates minutes across halftime when offline — shows honest "● LIVE · SYNC".
     * 4. Anchors the 24-hour post-match result hold to ACTUAL finishedAtMillis when known.
     */
    fun resolveWidgetState(
        fixtures: List<FixtureItem>,
        nowMillis: Long,
        demoPhase: DemoPhase = DemoPhase.REAL
    ): WidgetDisplayState? {
        val sorted = fixtures
            .filter { it.status.uppercase(Locale.ENGLISH) !in SKIP_CODES }
            .sortedBy { it.kickoffMillis }
        if (sorted.isEmpty()) return null

        if (demoPhase != DemoPhase.REAL) {
            val sampleNext = sorted.firstOrNull { it.status == "NS" } ?: sorted.first()
            val sampleNextAfter = sorted.firstOrNull { it.status == "NS" && it.id != sampleNext.id } ?: sampleNext
            val sampleCompleted = sorted.lastOrNull { it.status in FINISHED_CODES && it.hs != null } ?: sampleNext
            return when (demoPhase) {
                DemoPhase.PRE -> WidgetDisplayState(
                    mode = WidgetMode.COUNTDOWN,
                    fixture = sampleNext,
                    nextTransitionMillis = sampleNext.kickoffMillis,
                    statusText = "NEXT · DEMO",
                    isDemo = true
                )
                DemoPhase.LIVE -> WidgetDisplayState(
                    mode = WidgetMode.LIVE,
                    fixture = sampleCompleted.copy(hs = 2, `as` = 1, status = "2H", liveClock = "78'"),
                    nextTransitionMillis = nowMillis + 15 * 60_000L,
                    liveMinute = 78,
                    statusText = "● LIVE 78'",
                    isDemo = true,
                    liveClock = "78'"
                )
                DemoPhase.HOLD -> {
                    val outcome = sampleCompleted.clubOutcome ?: "WIN"
                    WidgetDisplayState(
                        mode = WidgetMode.RESULT_HOLD,
                        fixture = sampleCompleted,
                        nextTransitionMillis = nowMillis + 18 * 3_600_000L,
                        statusText = "FT · $outcome",
                        isDemo = true
                    )
                }
                DemoPhase.AFTER -> WidgetDisplayState(
                    mode = WidgetMode.COUNTDOWN,
                    fixture = sampleNextAfter,
                    nextTransitionMillis = sampleNextAfter.kickoffMillis,
                    statusText = "NEXT · +24H",
                    isDemo = true
                )
                DemoPhase.REAL -> error("unreachable")
            }
        }

        // Priority 1: Always surface an actively LIVE match ahead of any earlier 24h RESULT_HOLD
        sorted.firstOrNull { it.status.uppercase(Locale.ENGLISH) in LIVE_CODES }?.let { f ->
            val status = f.status.uppercase(Locale.ENGLISH)
            val clk = f.liveClock?.takeIf { it.isNotBlank() }
            val parsedMin = when {
                status == "HT" -> 45
                status == "ET" -> clk?.let { LiveMatchClient.parseClockMinute(it).coerceIn(90, 120) } ?: 105
                status == "PEN" -> 120
                clk != null -> LiveMatchClient.parseClockMinute(clk).coerceIn(1, 120)
                else -> null
            }
            val label = when {
                status == "HT" && clk != null -> "● HT · $clk"
                status == "HT" -> "● HT"
                status == "ET" && clk != null -> "● ET · $clk"
                status == "ET" -> "● ET"
                status == "PEN" -> "● PEN"
                clk != null -> "● LIVE $clk"
                else -> "● LIVE"
            }
            return WidgetDisplayState(WidgetMode.LIVE, f, nowMillis + 60_000L, parsedMin, label, liveClock = clk)
        }

        for (f in sorted) {
            val status = f.status.uppercase(Locale.ENGLISH)
            val actualFinish = f.finishedAtMillis ?: (f.kickoffMillis + DEFAULT_MATCH_DURATION_MS)
            val holdEnd = actualFinish + HOLD_AFTER_FT_MS

            // Explicit finished override with actual finishedAt anchor
            if (status in FINISHED_CODES) {
                if (nowMillis < holdEnd) {
                    val out = f.clubOutcome ?: "FT"
                    val label = when (status) {
                        "AET" -> "AET · $out"
                        "PEN_FT" -> "PEN · $out"
                        else -> "FT · $out"
                    }
                    return WidgetDisplayState(WidgetMode.RESULT_HOLD, f, holdEnd, statusText = label)
                }
                continue
            }

            // Scheduled (NS) fallback when offline or before first live sync
            val hasScore = f.hs != null && f.`as` != null
            when {
                nowMillis < f.kickoffMillis -> {
                    return WidgetDisplayState(WidgetMode.COUNTDOWN, f, f.kickoffMillis, statusText = "NEXT")
                }
                nowMillis < actualFinish -> {
                    return WidgetDisplayState(WidgetMode.LIVE, f, nowMillis + 60_000L, null, "● LIVE · SYNC")
                }
                !hasScore && nowMillis < actualFinish + 30L * 60_000L -> {
                    return WidgetDisplayState(WidgetMode.LIVE, f, nowMillis + 60_000L, null, "● AWAITING FT")
                }
                nowMillis < holdEnd -> {
                    val out = f.clubOutcome
                    val label = if (out != null) "FT · $out" else "FT · TBC"
                    return WidgetDisplayState(WidgetMode.RESULT_HOLD, f, holdEnd, statusText = label)
                }
            }
        }

        val last = sorted.last()
        return WidgetDisplayState(
            WidgetMode.RESULT_HOLD,
            last,
            nowMillis + HOLD_AFTER_FT_MS,
            statusText = if (last.clubOutcome != null) "FT · ${last.clubOutcome}" else "FINAL"
        )
    }
}
