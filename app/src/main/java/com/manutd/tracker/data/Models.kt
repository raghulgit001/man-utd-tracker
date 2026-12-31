package com.manutd.tracker.data

data class BarcelonaFeed(
    val version: String,
    val season: String,
    val coach: String,
    val streakText: String,
    val leaguePos: Int,
    val leaguePts: Int,
    val leagueGap: String,
    val leagueForm: List<String>,
    val uclPos: Int,
    val uclPts: Int,
    val uclPhase: String = "LEAGUE", // LEAGUE, PLAYOFF, R16, QF, SF, FINAL, CHAMPIONS, OUT
    val uclStatusText: String = "",
    val cup1Status: String = "Round of 16",
    val cup1Note: String = "Away at Stamford Bridge",
    val cup2Status: String = "Out (R3)",
    val cup2Note: String = "Lost 2–3 vs Brighton",
    val uclExitedAtUtc: String? = null,
    val cup1ExitedAtUtc: String? = null,
    val cup2ExitedAtUtc: String? = null,
    val newsUpdatedAtUtc: String = "",
    val newsTicker: List<NewsTickerItem> = emptyList(),
    val transferWindows: List<TransferWindowDef> = TransferWindowManager.DEFAULT_WINDOWS,
    val broadcastIndia: Map<String, String>,
    val availability: List<AvailabilityNote>,
    val matches: Map<String, MatchDetail>,
    val fixtures: List<FixtureItem>,
    val leagueTable: List<StandingRow>,
    val uclTable: List<StandingRow>,
    val squad: List<SquadPlayer>,
    val leaders: List<LeaderItem>,
    val yearStats: List<YearStat>
) {
    /**
     * Automatically displays league-table position during LEAGUE phase,
     * and switches cleanly to the knockout round label once the table phase ends.
     */
    val uclWidgetText: String
        get() = if (uclPhase.equals("LEAGUE", ignoreCase = true)) {
            "#$uclPos · ${uclPts} pts"
        } else {
            uclStatusText.ifBlank { uclPhase.uppercase() }
        }

    fun isCompVisibleInWidget(exitedAtUtc: String?, nowMillis: Long): Boolean {
        val exitedMs = MatchStateMachine.parseUtcIso(exitedAtUtc) ?: return true
        return nowMillis < exitedMs + MatchStateMachine.HOLD_AFTER_FT_MS
    }

    fun activeWidgetCups(nowMillis: Long): List<WidgetCupBadge> {
        val out = mutableListOf<WidgetCupBadge>()
        if (isCompVisibleInWidget(uclExitedAtUtc, nowMillis)) {
            out.add(WidgetCupBadge("UCL", uclWidgetText, "blue"))
        }
        if (isCompVisibleInWidget(cup1ExitedAtUtc, nowMillis)) {
            out.add(WidgetCupBadge("FA CUP", cup1Status, "green"))
        }
        if (isCompVisibleInWidget(cup2ExitedAtUtc, nowMillis)) {
            out.add(WidgetCupBadge("EFL", cup2Status, "rose"))
        }
        return out
    }
}

data class WidgetCupBadge(
    val label: String,
    val value: String,
    val colorKey: String // blue, green, rose
)

data class NewsTickerItem(
    val id: String = "",
    val tag: String,      // NEWS, TRANSFER, INJURY, CLUB, MATCH, UCL, CUP
    val headline: String,
    val source: String,
    val url: String,
    val journalist: String = "",
    val tier: Int = 2,    // 1 = Tier 1 journalist, 0 = Official Club, 2 = Tier 2 / General
    val publishedAtUtc: String = "",
    val isBreaking: Boolean = false
) {
    val publishedAtMillis: Long
        get() = MatchStateMachine.parseUtcIso(publishedAtUtc) ?: 0L

    fun isFreshBreaking(nowMillis: Long): Boolean {
        if (tier != 1) return false
        val pub = publishedAtMillis
        return if (pub > 0L) (nowMillis - pub) <= 48L * 3_600_000L else isBreaking
    }

    val badgeLabel: String
        get() = when {
            tier == 1 && journalist.isNotBlank() -> "TIER 1 · ${journalist.substringAfterLast(' ').uppercase()}"
            tier == 1 -> "TIER 1"
            tier == 0 -> "CLUB"
            else -> tag.uppercase()
        }
}

data class AvailabilityNote(
    val name: String,
    val status: String,
    val note: String
)

data class FixtureItem(
    val id: String,
    val month: String,
    val status: String, // NS, 1H, HT, 2H, ET, PEN, FT, AET, POSTP, CANC
    val comp: String,
    val round: String,
    val dateIST: String,
    val timeIST: String,
    val timeTbc: Boolean,
    val home: String,
    val away: String,
    val hs: Int?,
    val `as`: Int?,
    val res: String?,
    val venue: String,
    val scorers: String?,
    val kickoffMillis: Long,
    val finishedAtMillis: Long?,
    val detailId: String?,
    val liveClock: String? = null,
    val statusDetail: String? = null,
    val penH: Int? = null,
    val penA: Int? = null
) {
    val clubOutcome: String?
        get() {
            val h = hs ?: return null
            val a = `as` ?: return null
            val clubHome = home.contains("Manchester United", ignoreCase = true)
            val bs = if (clubHome) h else a
            val os = if (clubHome) a else h
            if (bs == os && status.equals("PEN_FT", ignoreCase = true) && penH != null && penA != null) {
                val bp = if (clubHome) penH else penA
                val op = if (clubHome) penA else penH
                if (bp != op) return if (bp > op) "WIN" else "LOSS"
            }
            return when {
                bs > os -> "WIN"
                bs == os -> "DRAW"
                else -> "LOSS"
            }
        }

    val scoreText: String
        get() = when {
            hs == null || `as` == null -> "–"
            penH != null && penA != null -> "$hs – ${`as`} ($penH–$penA pen)"
            else -> "$hs – ${`as`}"
        }
}

data class MatchDetail(
    val id: String,
    val status: String,
    val comp: String,
    val round: String,
    val dateIST: String,
    val timeIST: String,
    val localTime: String,
    val venue: String,
    val attendance: String,
    val referee: String,
    val kit: String,
    val home: String,
    val away: String,
    val scoreH: Int?,
    val scoreA: Int?,
    val ht: String?,
    val summary: String,
    val homeFormation: String,
    val awayFormation: String,
    val homeCoach: String,
    val awayCoach: String,
    val potm: PotmInfo?,
    val events: List<MatchEvent>,
    val commentary: List<CommentaryLine>,
    val momentum: List<Int>,
    val stats: List<StatGroup>,
    val homeXI: List<LineupPlayer>,
    val awayXI: List<LineupPlayer>,
    val homeSubs: List<BenchPlayer>,
    val awaySubs: List<BenchPlayer>,
    val h2h: H2HInfo,
    val shots: List<ShotPoint>,
    val liveClock: String? = null,
    val statusDetail: String? = null,
    val lastLiveSyncMillis: Long? = null,
    val kickoffMillis: Long = 0L,
    val penH: Int? = null,
    val penA: Int? = null
)

data class PotmInfo(val num: Int, val name: String, val team: String, val rating: Double, val note: String)
data class MatchEvent(val min: Int, val type: String, val team: String, val player: String, val detail: String, val score: String?, val clockLabel: String? = null)
data class CommentaryLine(val min: Int, val cat: String, val text: String, val clockLabel: String? = null)
data class StatGroup(val group: String, val items: List<StatRow>)
data class StatRow(val label: String, val h: Double, val a: Double, val fmt: String, val inv: Boolean)

data class LineupPlayer(
    val num: Int,
    val name: String,
    val pos: String,
    val rating: Double?,
    val x: Float,
    val y: Float,
    val tags: List<String>,
    val potm: Boolean,
    val stats: Map<String, String>
)

data class BenchPlayer(val num: Int, val name: String, val pos: String, val rating: Double?, val inMin: String?, val note: String)
data class H2HInfo(val title: String, val w: Int, val d: Int, val l: Int, val recent: List<H2HMatch>)
data class H2HMatch(val comp: String, val home: String, val hs: Int, val `as`: Int, val away: String, val res: String)
data class ShotPoint(val x: Float, val y: Float, val xg: Float, val outcome: String, val player: String)

data class StandingRow(
    val pos: Int,
    val team: String,
    val p: Int,
    val w: Int,
    val d: Int,
    val l: Int,
    val gf: Int?,
    val ga: Int?,
    val gd: String,
    val pts: Int,
    val form: List<String>,
    val zone: String?,
    val note: String?
)

data class SquadPlayer(
    val num: Int,
    val name: String,
    val pos: String,
    val nat: String,
    val age: Int,
    val apps: Int,
    val goals: Int,
    val ends: Int,
    val note: String
)

data class LeaderItem(val title: String, val name: String, val value: String, val sub: String)
data class YearStat(val label: String, val value: String)

enum class WidgetMode { COUNTDOWN, LIVE, RESULT_HOLD }

enum class WidgetTint(val label: String) {
    MINIMAL("Minimal Glass"),
    RED_DEVILS("Red Devils"),
    MIDNIGHT("Midnight"),
    LIGHT_FROST("Light Frost")
}

enum class DemoPhase(val label: String) {
    REAL("Real Clock"),
    PRE("Pre-Match"),
    LIVE("LIVE 78'"),
    HOLD("24h Result"),
    AFTER("After 24h")
}

data class WidgetSettings(
    val opacityPercent: Int = 46, // 20..85
    val tint: WidgetTint = WidgetTint.MINIMAL,
    val spoilerBlur: Boolean = false,
    val showVenue: Boolean = true,
    val showScorers: Boolean = true,
    val compactCountdown: Boolean = false,
    val showStadiumBg: Boolean = true,
    val showNewsTicker: Boolean = true,
    val tier1Notifications: Boolean = false,
    val showTransferWindow: Boolean = true,
    val tier1OnlyWhenClosed: Boolean = true,
    val transferWindowDemo: TransferWindowDemo = TransferWindowDemo.AUTO,
    val demoPhase: DemoPhase = DemoPhase.REAL,
    val matchAlertsKickoff: Boolean = false,
    val matchAlertsGoals: Boolean = false,
    val matchAlertsCards: Boolean = false,
    val matchAlertsHalfFull: Boolean = false
)

data class WidgetDisplayState(
    val mode: WidgetMode,
    val fixture: FixtureItem,
    val nextTransitionMillis: Long,
    val liveMinute: Int? = null,
    val statusText: String = "NEXT",
    val isDemo: Boolean = false,
    val liveClock: String? = null
)
