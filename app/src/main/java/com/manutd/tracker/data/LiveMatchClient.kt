package com.manutd.tracker.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

data class LiveMatchOverlay(
    val espnEventId: String,
    val leagueSlug: String,
    val compName: String,
    val statusCode: String,       // NS, 1H, HT, 2H, ET, PEN, FT, AET, PEN_FT, POSTP, CANC
    val displayClock: String?,    // Exact referee clock verbatim e.g. "45'+3'", "46'", "90'+7'"
    val statusDetail: String?,    // e.g. "HT", "FT", "28'", "45'+3'"
    val period: Int,
    val home: String,
    val away: String,
    val scoreH: Int?,
    val scoreA: Int?,
    val htScore: String?,
    val kickoffMillis: Long,
    val finishedAtMillis: Long?,
    val fetchedAtMillis: Long,
    val venue: String,
    val attendance: String,
    val referee: String,
    val homeFormation: String,
    val awayFormation: String,
    val events: List<MatchEvent>,
    val commentary: List<CommentaryLine>,
    val stats: List<StatGroup>,
    val homeXI: List<LineupPlayer>,
    val awayXI: List<LineupPlayer>,
    val homeSubs: List<BenchPlayer>,
    val awaySubs: List<BenchPlayer>,
    val penH: Int? = null,
    val penA: Int? = null
)

data class LiveStandingsOverlay(
    val leagueTable: List<StandingRow>,
    val leaguePos: Int?,
    val leaguePts: Int?,
    val leagueGap: String?,
    val streakText: String?,
    val uclTable: List<StandingRow>,
    val uclPos: Int?,
    val uclPts: Int?,
    val fetchedAtMillis: Long
)

object LiveMatchClient {
    private const val TAG = "LiveMatchClient"
    private const val CACHE_FILE = "live_match_overlay.json"
    private const val STANDINGS_CACHE_FILE = "live_standings_overlay.json"
    private const val SCHEDULE_CACHE_FILE = "live_schedule_overlay.json"
    private const val HISTORY_CACHE_FILE = "live_match_history.json"
    private const val TEAM_ID = "360" // Manchester United ESPN team ID
    private const val CLUB_KEYWORD = "manchester united"
    private const val DOMESTIC_SLUG = "eng.1"
    private const val DOMESTIC_LEAGUE = "Premier League"

    private val LEAGUES = listOf(
        "eng.1" to "Premier League",
        "uefa.champions" to "Champions League",
        "eng.fa" to "FA Cup",
        "eng.league_cup" to "EFL Cup"
    )

    @Volatile
    private var cachedOverlay: LiveMatchOverlay? = null

    @Volatile
    private var cachedStandings: LiveStandingsOverlay? = null

    @Volatile
    private var cachedSchedule: List<FixtureItem>? = null

    @Volatile
    private var cachedHistory: Map<String, FixtureItem>? = null

    @Volatile
    private var lastAttemptMillis: Long = 0L

    @Volatile
    private var lastStandingsAttemptMillis: Long = 0L

    @Volatile
    private var lastScheduleAttemptMillis: Long = 0L

    @Volatile
    var isOfflineError: Boolean = false
        private set

    fun estimateFinishedAt(
        statusCode: String,
        kickoffMillis: Long,
        fetchedAtMillis: Long,
        existingFinishedAtMillis: Long?
    ): Long? {
        if (statusCode !in MatchStateMachine.FINISHED_CODES) return null
        val expectedDurationMs = when (statusCode) {
            "PEN_FT" -> 180L * 60_000L
            "AET" -> 165L * 60_000L
            else -> 120L * 60_000L
        }
        val minReasonable = kickoffMillis + 90L * 60_000L
        val maxReasonable = kickoffMillis + expectedDurationMs + 40L * 60_000L
        if (existingFinishedAtMillis != null && existingFinishedAtMillis in minReasonable..maxReasonable) {
            return existingFinishedAtMillis
        }
        if (fetchedAtMillis in minReasonable..(kickoffMillis + expectedDurationMs + 30L * 60_000L)) {
            return fetchedAtMillis
        }
        return kickoffMillis + expectedDurationMs
    }

    fun loadCachedOverlay(context: Context): LiveMatchOverlay? {
        cachedOverlay?.let { return it }
        return runCatching {
            val f = File(context.applicationContext.filesDir, CACHE_FILE)
            if (!f.exists() || f.length() < 40) return null
            val wrapper = JSONObject(f.readText())
            val summaryJson = wrapper.optString("summaryJson")
            val leagueSlug = wrapper.optString("leagueSlug", DOMESTIC_SLUG)
            val compName = wrapper.optString("compName", DOMESTIC_LEAGUE)
            val eventId = wrapper.optString("eventId")
            val fetchedAt = wrapper.optLong("fetchedAtMillis", 0L)
            val prevFinished = if (wrapper.isNull("finishedAtMillis")) null else wrapper.optLong("finishedAtMillis")
            if (summaryJson.isBlank() || eventId.isBlank()) return null
            val parsed = parseSummaryJson(eventId, leagueSlug, compName, summaryJson, fetchedAt, prevFinished)
            cachedOverlay = parsed
            parsed
        }.onFailure {
            Log.w(TAG, "Failed to read cached live overlay", it)
        }.getOrNull()
    }

    fun loadCachedSchedule(context: Context): List<FixtureItem> {
        cachedSchedule?.let { return it }
        return runCatching {
            val f = File(context.applicationContext.filesDir, SCHEDULE_CACHE_FILE)
            if (!f.exists() || f.length() < 10) return emptyList()
            val arr = JSONArray(f.readText())
            val out = mutableListOf<FixtureItem>()
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { out.add(fixtureFromCacheJson(it)) }
            }
            cachedSchedule = out
            out
        }.getOrDefault(emptyList())
    }

    fun loadCachedHistory(context: Context): Map<String, FixtureItem> {
        cachedHistory?.let { return it }
        return runCatching {
            val f = File(context.applicationContext.filesDir, HISTORY_CACHE_FILE)
            if (!f.exists() || f.length() < 10) return emptyMap()
            val obj = JSONObject(f.readText())
            val out = mutableMapOf<String, FixtureItem>()
            obj.keys().forEach { k ->
                obj.optJSONObject(k)?.let { out[k] = fixtureFromCacheJson(it) }
            }
            cachedHistory = out
            out
        }.getOrDefault(emptyMap())
    }

    private fun saveHistoryItem(context: Context, overlay: LiveMatchOverlay) {
        if (overlay.statusCode !in MatchStateMachine.FINISHED_CODES && overlay.statusCode !in MatchStateMachine.SKIP_CODES) return
        runCatching {
            val map = loadCachedHistory(context).toMutableMap()
            val scorerSummary = overlay.events
                .filter { it.type == "goal" }
                .joinToString(", ") { e -> "${e.player.substringAfterLast(' ')} ${e.clockLabel ?: "${e.min}'"}" }
                .ifBlank { null }
            val fix = FixtureItem(
                id = "espn-${overlay.espnEventId}",
                month = monthLabel(overlay.kickoffMillis),
                status = overlay.statusCode,
                comp = overlay.compName,
                round = overlay.statusDetail ?: "FT",
                dateIST = MatchStateMachine.formatIstKickoff(overlay.kickoffMillis).substringBefore(" ·"),
                timeIST = MatchStateMachine.formatIstKickoff(overlay.kickoffMillis).substringAfter(" · "),
                timeTbc = false,
                home = overlay.home,
                away = overlay.away,
                hs = overlay.scoreH,
                `as` = overlay.scoreA,
                res = computeRes(overlay.home, overlay.away, overlay.scoreH, overlay.scoreA, overlay.statusCode, overlay.penH, overlay.penA),
                venue = overlay.venue,
                scorers = scorerSummary,
                kickoffMillis = overlay.kickoffMillis,
                finishedAtMillis = overlay.finishedAtMillis,
                detailId = "espn-${overlay.espnEventId}",
                liveClock = overlay.displayClock,
                statusDetail = overlay.statusDetail,
                penH = overlay.penH,
                penA = overlay.penA
            )
            map[overlay.espnEventId] = fix
            val obj = JSONObject()
            map.forEach { (k, v) -> obj.put(k, fixtureToCacheJson(v)) }
            File(context.applicationContext.filesDir, HISTORY_CACHE_FILE).writeText(obj.toString())
            cachedHistory = map
        }
    }

    fun isInActiveWindow(fixtures: List<FixtureItem>, overlay: LiveMatchOverlay?, nowMillis: Long): Boolean {
        if (overlay != null && overlay.statusCode in MatchStateMachine.LIVE_CODES) return true
        return fixtures.any { f ->
            val st = f.status.uppercase(Locale.ENGLISH)
            if (st in MatchStateMachine.LIVE_CODES) return@any true
            if (st in MatchStateMachine.SKIP_CODES) return@any false
            val delta = nowMillis - f.kickoffMillis
            delta in (-20L * 60_000L)..(210L * 60_000L)
        }
    }

    suspend fun refreshAll(context: Context, force: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        val scRes = refreshSchedule(context, minIntervalMs = if (force) 0L else 30L * 60_000L)
        val mRes = refreshFromEspn(context, minIntervalMs = if (force) 0L else 20_000L)
        val sRes = refreshStandings(context, minIntervalMs = if (force) 0L else 60_000L)
        val anyOk = mRes.isSuccess || sRes.isSuccess || scRes.isSuccess
        if (anyOk) isOfflineError = false
        anyOk
    }

    private fun leagueSlugForComp(compName: String): String =
        LEAGUES.firstOrNull { it.second.equals(compName, ignoreCase = true) }?.first ?: DOMESTIC_SLUG

    suspend fun refreshFromEspn(
        context: Context,
        minIntervalMs: Long = 20_000L
    ): Result<LiveMatchOverlay?> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (now - lastAttemptMillis < minIntervalMs && cachedOverlay != null) {
            return@withContext Result.success(cachedOverlay)
        }
        lastAttemptMillis = now

        runCatching {
            val prev = loadCachedOverlay(context)
            val candidates = mutableListOf<CandidateEvent>()
            var networkHits = 0

            for ((slug, compName) in LEAGUES) {
                runCatching {
                    val url = "https://site.api.espn.com/apis/site/v2/sports/soccer/$slug/scoreboard"
                    val body = httpGet(url)
                    networkHits++
                    val evs = JSONObject(body).optJSONArray("events") ?: return@runCatching
                    for (i in 0 until evs.length()) {
                        val ev = evs.optJSONObject(i) ?: continue
                        val comp = ev.optJSONArray("competitions")?.optJSONObject(0) ?: continue
                        val competitors = comp.optJSONArray("competitors") ?: continue
                        var matchesClub = false
                        for (j in 0 until competitors.length()) {
                            val teamId = competitors.optJSONObject(j)?.optJSONObject("team")?.optString("id")
                            if (teamId == TEAM_ID) matchesClub = true
                        }
                        if (!matchesClub) continue
                        val evId = ev.optString("id")
                        val koMs = parseEspnUtc(ev.optString("date")) ?: continue
                        val stType = ev.optJSONObject("status")?.optJSONObject("type")
                        val state = stType?.optString("state", "pre") ?: "pre"
                        val stName = stType?.optString("name", "") ?: ""
                        val completed = stType?.optBoolean("completed", false) ?: false
                        val mappedStatus = mapEspnStatus(stName, 0, completed)
                        if (mappedStatus in MatchStateMachine.SKIP_CODES) continue
                        if (evId.isNotBlank()) {
                            candidates.add(CandidateEvent(evId, slug, compName, state, mappedStatus, koMs))
                        }
                    }
                }.onFailure {
                    Log.w(TAG, "Scoreboard check skipped for $slug: ${it.message}")
                }
            }

            if (networkHits == 0) {
                isOfflineError = true
                error("No network connection")
            }
            isOfflineError = false

            // Fallback to the next upcoming ESPN event from the cached season schedule
            // when today's /scoreboard has no active/recent club match (prevents sticking on old FT games).
            val nextFromSchedule = loadCachedSchedule(context)
                .filter { f ->
                    f.id.startsWith("espn-") &&
                        f.status == "NS" &&
                        f.kickoffMillis >= now - 3_600_000L
                }
                .minByOrNull { it.kickoffMillis }
                ?.let { f ->
                    CandidateEvent(
                        eventId = f.id.removePrefix("espn-"),
                        leagueSlug = leagueSlugForComp(f.comp),
                        compName = f.comp,
                        state = "pre",
                        mappedStatus = "NS",
                        kickoffMillis = f.kickoffMillis
                    )
                }

            val chosen = candidates.firstOrNull { it.state == "in" }
                ?: candidates.filter { c ->
                    if (c.state != "post") return@filter false
                    val estFin = estimateFinishedAt(c.mappedStatus, c.kickoffMillis, now, null) ?: c.kickoffMillis
                    now < estFin + MatchStateMachine.HOLD_AFTER_FT_MS
                }.maxByOrNull { it.kickoffMillis }
                ?: candidates.filter { it.state == "pre" && it.kickoffMillis >= now - 3_600_000L }
                    .minByOrNull { it.kickoffMillis }
                ?: nextFromSchedule
                ?: return@runCatching null

            // Archive previous finished match before switching overlay to the next game
            if (prev != null && prev.espnEventId != chosen.eventId) {
                saveHistoryItem(context, prev)
            }

            val summaryUrl = "https://site.api.espn.com/apis/site/v2/sports/soccer/${chosen.leagueSlug}/summary?event=${chosen.eventId}"
            val summaryJson = httpGet(summaryUrl)
            val prevFinished = if (prev != null && prev.espnEventId == chosen.eventId) prev.finishedAtMillis else null
            val fetchedNow = System.currentTimeMillis()
            val overlay = parseSummaryJson(
                eventId = chosen.eventId,
                leagueSlug = chosen.leagueSlug,
                compName = chosen.compName,
                summaryJson = summaryJson,
                fetchedAtMillis = fetchedNow,
                existingFinishedAtMillis = prevFinished
            ) ?: return@runCatching prev

            val wrapper = JSONObject().apply {
                put("eventId", overlay.espnEventId)
                put("leagueSlug", overlay.leagueSlug)
                put("compName", overlay.compName)
                put("fetchedAtMillis", fetchedNow)
                if (overlay.finishedAtMillis != null) put("finishedAtMillis", overlay.finishedAtMillis)
                put("summaryJson", summaryJson)
            }
            File(context.applicationContext.filesDir, CACHE_FILE).writeText(wrapper.toString())
            cachedOverlay = overlay
            saveHistoryItem(context, overlay)
            runCatching { MatchAlertsNotifier.maybeNotify(context, prev, overlay) }
            overlay
        }.onFailure {
            isOfflineError = true
        }
    }

    suspend fun refreshSchedule(
        context: Context,
        minIntervalMs: Long = 30L * 60_000L
    ): Result<List<FixtureItem>> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (now - lastScheduleAttemptMillis < minIntervalMs && !cachedSchedule.isNullOrEmpty()) {
            return@withContext Result.success(cachedSchedule!!)
        }
        lastScheduleAttemptMillis = now

        runCatching {
            val outById = mutableMapOf<String, FixtureItem>()
            var networkHits = 0
            for ((slug, compName) in LEAGUES) {
                for (suffix in listOf("", "?fixture=true")) {
                    runCatching {
                        val url = "https://site.api.espn.com/apis/site/v2/sports/soccer/$slug/teams/$TEAM_ID/schedule$suffix"
                        val body = httpGet(url)
                        networkHits++
                        val evs = JSONObject(body).optJSONArray("events") ?: return@runCatching
                        for (i in 0 until evs.length()) {
                            val ev = evs.optJSONObject(i) ?: continue
                            val parsed = parseScheduleEvent(ev, compName) ?: continue
                            outById[parsed.id] = parsed
                        }
                    }.onFailure {
                        Log.w(TAG, "Schedule sync skipped for $slug$suffix: ${it.message}")
                    }
                }
            }
            if (networkHits == 0) {
                isOfflineError = true
                error("No network connection")
            }
            isOfflineError = false
            val sorted = outById.values.sortedBy { it.kickoffMillis }
            if (sorted.isNotEmpty()) {
                val arr = JSONArray()
                sorted.forEach { arr.put(fixtureToCacheJson(it)) }
                File(context.applicationContext.filesDir, SCHEDULE_CACHE_FILE).writeText(arr.toString())
                cachedSchedule = sorted
            }
            sorted
        }
    }

    private fun parseScheduleEvent(ev: JSONObject, compName: String): FixtureItem? {
        val evId = ev.optString("id").takeIf { it.isNotBlank() } ?: return null
        val comp = ev.optJSONArray("competitions")?.optJSONObject(0) ?: return null
        val koMs = parseEspnUtc(ev.optString("date").ifBlank { comp.optString("date") }) ?: return null
        val stType = comp.optJSONObject("status")?.optJSONObject("type")
        val stName = stType?.optString("name", "")
        val completed = stType?.optBoolean("completed", false) ?: false
        val period = comp.optJSONObject("status")?.optInt("period", 0) ?: 0
        val statusCode = mapEspnStatus(stName, period, completed)
        val displayClock = comp.optJSONObject("status")?.optString("displayClock", "")?.trim()?.ifBlank { null }
        val statusDetail = stType?.optString("shortDetail", "")?.trim()?.ifBlank { null }
        val venueObj = comp.optJSONObject("venue")
        val venue = listOfNotNull(
            venueObj?.optString("fullName")?.takeIf { it.isNotBlank() },
            venueObj?.optJSONObject("address")?.optString("city")?.takeIf { it.isNotBlank() }
        ).joinToString(", ")

        val competitors = comp.optJSONArray("competitors") ?: return null
        var home = "Home"
        var away = "Away"
        var hs: Int? = null
        var `as`: Int? = null
        var penH: Int? = null
        var penA: Int? = null
        for (j in 0 until competitors.length()) {
            val c = competitors.optJSONObject(j) ?: continue
            val isHome = c.optString("homeAway").equals("home", true)
            val name = c.optJSONObject("team")?.optString("displayName") ?: continue
            val sc = parseFlexibleScore(c.opt("score"))
            val pen = parseFlexibleScore(c.opt("shootoutScore"))
            if (isHome) {
                home = name
                hs = if (statusCode == "NS") null else sc
                penH = pen
            } else {
                away = name
                `as` = if (statusCode == "NS") null else sc
                penA = pen
            }
        }
        val estFin = estimateFinishedAt(statusCode, koMs, koMs + 180L * 60_000L, null)
        val res = computeRes(home, away, hs, `as`, statusCode, penH, penA)
        val ist = MatchStateMachine.formatIstKickoff(koMs)
        return FixtureItem(
            id = "espn-$evId",
            month = monthLabel(koMs),
            status = statusCode,
            comp = compName,
            round = ev.optJSONObject("seasonType")?.optString("name")?.takeIf { it.isNotBlank() } ?: statusDetail.orEmpty(),
            dateIST = ist.substringBefore(" ·"),
            timeIST = ist.substringAfter(" · "),
            timeTbc = false,
            home = home,
            away = away,
            hs = hs,
            `as` = `as`,
            res = res,
            venue = venue,
            scorers = null,
            kickoffMillis = koMs,
            finishedAtMillis = estFin,
            detailId = null,
            liveClock = displayClock,
            statusDetail = statusDetail,
            penH = penH,
            penA = penA
        )
    }

    private fun parseFlexibleScore(raw: Any?): Int? {
        return when (raw) {
            is Number -> raw.toInt()
            is String -> raw.trim().toIntOrNull()
            is JSONObject -> raw.optString("displayValue").toIntOrNull()
                ?: raw.optDouble("value", Double.NaN).takeIf { !it.isNaN() }?.toInt()
            else -> null
        }
    }

    private fun monthLabel(millis: Long): String {
        val fmt = SimpleDateFormat("MMMM yyyy", Locale.ENGLISH).apply {
            timeZone = TimeZone.getTimeZone("Asia/Kolkata")
        }
        return fmt.format(java.util.Date(millis))
    }

    private data class CandidateEvent(
        val eventId: String,
        val leagueSlug: String,
        val compName: String,
        val state: String,
        val mappedStatus: String,
        val kickoffMillis: Long
    )

    private fun httpGet(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 6000
            readTimeout = 7000
            setRequestProperty("User-Agent", "ManUtdTracker-Android/1.6")
        }
        return try {
            if (conn.responseCode != 200) error("HTTP ${conn.responseCode}")
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    fun parseEspnUtc(iso: String?): Long? {
        if (iso.isNullOrBlank()) return null
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm'Z'",
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'"
        )
        for (p in patterns) {
            runCatching {
                val fmt = SimpleDateFormat(p, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                val parsed = fmt.parse(iso)?.time
                if (parsed != null) return parsed
            }
        }
        return null
    }

    fun mapEspnStatus(statusName: String?, period: Int, completed: Boolean): String {
        val name = statusName?.uppercase(Locale.ENGLISH).orEmpty()
        return when {
            name == "STATUS_HALFTIME" -> "HT"
            name == "STATUS_FIRST_HALF" -> "1H"
            name == "STATUS_SECOND_HALF" -> "2H"
            name == "STATUS_HALF_OVERTIME" || name == "STATUS_OVERTIME" ||
                name == "STATUS_EXTRA_TIME" || name == "STATUS_END_OF_REGULATION" -> "ET"
            name == "STATUS_SHOOTOUT" || name == "STATUS_PENALTIES" -> "PEN"
            name == "STATUS_FINAL_AET" -> "AET"
            name == "STATUS_FINAL_PEN" -> "PEN_FT"
            name == "STATUS_POSTPONED" -> "POSTP"
            name == "STATUS_CANCELED" || name == "STATUS_ABANDONED" -> "CANC"
            name == "STATUS_FULL_TIME" || name.startsWith("STATUS_FINAL") || completed -> "FT"
            name == "STATUS_IN_PROGRESS" -> if (period >= 2) "2H" else "1H"
            else -> "NS"
        }
    }

    fun parseClockMinute(clockDisplay: String?): Int {
        if (clockDisplay.isNullOrBlank()) return 0
        val base = Regex("""(\d+)""").find(clockDisplay)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        return base.coerceIn(0, 130)
    }

    fun parseSummaryJson(
        eventId: String,
        leagueSlug: String,
        compName: String,
        summaryJson: String,
        fetchedAtMillis: Long,
        existingFinishedAtMillis: Long? = null
    ): LiveMatchOverlay? {
        return runCatching {
            val root = JSONObject(summaryJson)
            val comp = root.optJSONObject("header")
                ?.optJSONArray("competitions")
                ?.optJSONObject(0) ?: return null

            val statusObj = comp.optJSONObject("status")
            val statusType = statusObj?.optJSONObject("type")
            val statusName = statusType?.optString("name", "")
            val completed = statusType?.optBoolean("completed", false) ?: false
            val period = statusObj?.optInt("period", 0) ?: 0
            val rawDisplayClock = statusObj?.optString("displayClock", "")?.trim()?.ifBlank { null }
            val statusDetail = statusType?.optString("shortDetail", "")?.trim()?.ifBlank { null }
            val statusCode = mapEspnStatus(statusName, period, completed)

            val competitors = comp.optJSONArray("competitors") ?: JSONArray()
            var homeName = "Home"
            var awayName = "Away"
            var homeTeamId = ""
            var awayTeamId = ""
            var homeScore: Int? = null
            var awayScore: Int? = null
            var penH: Int? = null
            var penA: Int? = null
            var htH: Int? = null
            var htA: Int? = null
            for (i in 0 until competitors.length()) {
                val c = competitors.optJSONObject(i) ?: continue
                val isHome = c.optString("homeAway").equals("home", true)
                val teamObj = c.optJSONObject("team")
                val teamName = teamObj?.optString("displayName") ?: if (isHome) "Home" else "Away"
                val tid = teamObj?.optString("id").orEmpty()
                val sc = parseFlexibleScore(c.opt("score"))
                val pen = parseFlexibleScore(c.opt("shootoutScore"))
                val ls = c.optJSONArray("linescores")
                val firstHalf = ls?.optJSONObject(0)?.optDouble("value", Double.NaN)?.takeIf { !it.isNaN() }?.toInt()
                if (isHome) {
                    homeName = teamName
                    homeTeamId = tid
                    homeScore = if (statusCode == "NS" && sc == 0) null else sc
                    penH = pen
                    htH = firstHalf
                } else {
                    awayName = teamName
                    awayTeamId = tid
                    awayScore = if (statusCode == "NS" && sc == 0) null else sc
                    penA = pen
                    htA = firstHalf
                }
            }
            val htScore = if (htH != null && htA != null && statusCode != "NS" && statusCode != "1H") "$htH–$htA" else null

            val koMs = parseEspnUtc(comp.optString("date")) ?: fetchedAtMillis
            val finishedAt = estimateFinishedAt(statusCode, koMs, fetchedAtMillis, existingFinishedAtMillis)

            val gameInfo = root.optJSONObject("gameInfo")
            val venueObj = gameInfo?.optJSONObject("venue")
            val venueName = listOfNotNull(
                venueObj?.optString("fullName")?.takeIf { it.isNotBlank() },
                venueObj?.optJSONObject("address")?.optString("city")?.takeIf { it.isNotBlank() }
            ).joinToString(", ")
            val attendance = gameInfo?.optInt("attendance", 0)?.takeIf { it > 0 }?.let { String.format(Locale.ENGLISH, "%,d", it) }.orEmpty()
            val referee = gameInfo?.optJSONArray("officials")?.optJSONObject(0)?.optString("displayName").orEmpty()

            val eventsOut = mutableListOf<MatchEvent>()
            val keyEvents = root.optJSONArray("keyEvents") ?: JSONArray()
            for (i in 0 until keyEvents.length()) {
                val e = keyEvents.optJSONObject(i) ?: continue
                val typeSlug = e.optJSONObject("type")?.optString("type", "")?.lowercase(Locale.ENGLISH).orEmpty()
                val mappedType = when {
                    typeSlug.contains("own-goal") -> "goal"
                    typeSlug.contains("goal") && !typeSlug.contains("no-goal") -> "goal"
                    typeSlug.contains("red-card") || typeSlug.contains("second-yellow") -> "red"
                    typeSlug.contains("yellow-card") -> "yellow"
                    typeSlug.contains("sub") -> "sub"
                    else -> continue
                }
                val clk = e.optJSONObject("clock")?.optString("displayValue", "")?.trim()?.ifBlank { null }
                val min = parseClockMinute(clk)
                val evTeamObj = e.optJSONObject("team")
                val evTeamId = evTeamObj?.optString("id").orEmpty()
                val evTeamName = evTeamObj?.optString("displayName").orEmpty()
                val teamSide = when {
                    evTeamId.isNotBlank() && homeTeamId.isNotBlank() && evTeamId == homeTeamId -> "home"
                    evTeamId.isNotBlank() && awayTeamId.isNotBlank() && evTeamId == awayTeamId -> "away"
                    evTeamName.equals(homeName, ignoreCase = true) -> "home"
                    evTeamName.equals(awayName, ignoreCase = true) -> "away"
                    else -> "away"
                }
                val parts = e.optJSONArray("participants")
                val p0 = parts?.optJSONObject(0)?.optJSONObject("athlete")?.optString("displayName").orEmpty()
                val p1 = parts?.optJSONObject(1)?.optJSONObject("athlete")?.optString("displayName").orEmpty()
                val shortTxt = e.optString("shortText").ifBlank { e.optString("text") }
                val player = when {
                    mappedType == "sub" && p0.isNotBlank() -> "$p0 IN"
                    p0.isNotBlank() -> p0
                    shortTxt.isNotBlank() -> shortTxt.take(40)
                    else -> evTeamName
                }
                val detail = when {
                    mappedType == "goal" && typeSlug.contains("own-goal") -> "Own Goal"
                    mappedType == "goal" && typeSlug.contains("penalty") -> "Penalty"
                    mappedType == "goal" && p1.isNotBlank() -> "Assist: $p1"
                    mappedType == "goal" -> "Goal"
                    mappedType == "red" -> "Red card"
                    mappedType == "yellow" -> "Yellow card"
                    mappedType == "sub" && p1.isNotBlank() -> "$p1 OUT"
                    mappedType == "sub" -> "Substitution"
                    else -> shortTxt
                }
                eventsOut.add(MatchEvent(min, mappedType, teamSide, player, detail, null, clk))
            }

            val commOut = mutableListOf<CommentaryLine>()
            val commArr = root.optJSONArray("commentary") ?: JSONArray()
            for (i in 0 until commArr.length()) {
                val c = commArr.optJSONObject(i) ?: continue
                val txt = c.optString("text").trim()
                if (txt.isBlank()) continue
                val clk = c.optJSONObject("time")?.optString("displayValue", "")?.trim()?.ifBlank { null }
                val min = if (clk.isNullOrBlank()) -1 else parseClockMinute(clk)
                val cat = if (Regex("goal|penalty|red card|halftime|full time|second half|first half", RegexOption.IGNORE_CASE).containsMatchIn(txt)) "key" else "all"
                commOut.add(CommentaryLine(min, cat, txt, clk))
            }

            val statGroups = mutableListOf<StatGroup>()
            val boxTeams = root.optJSONObject("boxscore")?.optJSONArray("teams")
            if (boxTeams != null && boxTeams.length() >= 2) {
                val t0 = boxTeams.optJSONObject(0)
                val t1 = boxTeams.optJSONObject(1)
                val firstIsHome = t0?.optString("homeAway")?.equals("home", true) ?: true
                val homeStatsArr = (if (firstIsHome) t0 else t1)?.optJSONArray("statistics") ?: JSONArray()
                val awayStatsArr = (if (firstIsHome) t1 else t0)?.optJSONArray("statistics") ?: JSONArray()
                val awayMap = mutableMapOf<String, Double>()
                for (i in 0 until awayStatsArr.length()) {
                    val s = awayStatsArr.optJSONObject(i) ?: continue
                    val v = s.optString("displayValue").replace("%", "").toDoubleOrNull() ?: continue
                    awayMap[s.optString("name")] = v
                }
                val wanted = listOf(
                    "possessionPct" to ("Possession" to "pct"),
                    "totalShots" to ("Total Shots" to "int"),
                    "shotsOnTarget" to ("Shots on Target" to "int"),
                    "wonCorners" to ("Corners" to "int"),
                    "foulsCommitted" to ("Fouls" to "int"),
                    "yellowCards" to ("Yellow Cards" to "int"),
                    "redCards" to ("Red Cards" to "int"),
                    "offsides" to ("Offsides" to "int"),
                    "saves" to ("Saves" to "int")
                )
                val rows = mutableListOf<StatRow>()
                val homeMap = mutableMapOf<String, Double>()
                for (i in 0 until homeStatsArr.length()) {
                    val s = homeStatsArr.optJSONObject(i) ?: continue
                    val v = s.optString("displayValue").replace("%", "").toDoubleOrNull() ?: continue
                    homeMap[s.optString("name")] = v
                }
                for ((key, meta) in wanted) {
                    val hv = homeMap[key] ?: continue
                    val av = awayMap[key] ?: continue
                    rows.add(StatRow(meta.first, hv, av, meta.second, key == "foulsCommitted" || key == "yellowCards" || key == "redCards"))
                }
                if (rows.isNotEmpty()) statGroups.add(StatGroup("Live Match Stats", rows))
            }

            var homeForm = ""
            var awayForm = ""
            var homeXI = emptyList<LineupPlayer>()
            var awayXI = emptyList<LineupPlayer>()
            var homeSubs = emptyList<BenchPlayer>()
            var awaySubs = emptyList<BenchPlayer>()
            val rosters = root.optJSONArray("rosters") ?: JSONArray()
            for (i in 0 until rosters.length()) {
                val r = rosters.optJSONObject(i) ?: continue
                val isHome = r.optString("homeAway").equals("home", true)
                val fm = r.optString("formation", "")
                val arr = r.optJSONArray("roster") ?: JSONArray()
                val starters = mutableListOf<LineupPlayer>()
                val bench = mutableListOf<BenchPlayer>()
                for (j in 0 until arr.length()) {
                    val p = arr.optJSONObject(j) ?: continue
                    val jersey = p.optString("jersey").toIntOrNull() ?: 0
                    val name = p.optJSONObject("athlete")?.optString("displayName") ?: continue
                    val pos = p.optJSONObject("position")?.optString("abbreviation") ?: "MF"
                    val isStarter = p.optBoolean("starter", false)
                    val subbedIn = p.optBoolean("subbedIn", false)
                    val subbedOut = p.optBoolean("subbedOut", false)
                    val tags = mutableListOf<String>()
                    if (subbedOut) tags.add("SUB")
                    if (isStarter) {
                        val (px, py) = defaultPitchCoords(pos, starters.size)
                        starters.add(LineupPlayer(jersey, name, pos, null, px, py, tags, false, emptyMap()))
                    } else {
                        val note = if (subbedIn) "Subbed on" else "Unused sub"
                        bench.add(BenchPlayer(jersey, name, pos, null, if (subbedIn) "ON" else null, note))
                    }
                }
                if (isHome) {
                    homeForm = fm
                    homeXI = starters
                    homeSubs = bench
                } else {
                    awayForm = fm
                    awayXI = starters
                    awaySubs = bench
                }
            }

            LiveMatchOverlay(
                espnEventId = eventId,
                leagueSlug = leagueSlug,
                compName = compName,
                statusCode = statusCode,
                displayClock = rawDisplayClock,
                statusDetail = statusDetail,
                period = period,
                home = homeName,
                away = awayName,
                scoreH = homeScore,
                scoreA = awayScore,
                htScore = htScore,
                kickoffMillis = koMs,
                finishedAtMillis = finishedAt,
                fetchedAtMillis = fetchedAtMillis,
                venue = venueName,
                attendance = attendance,
                referee = referee,
                homeFormation = homeForm,
                awayFormation = awayForm,
                events = eventsOut,
                commentary = commOut.asReversed(),
                stats = statGroups,
                homeXI = homeXI,
                awayXI = awayXI,
                homeSubs = homeSubs,
                awaySubs = awaySubs,
                penH = penH,
                penA = penA
            )
        }.onFailure {
            Log.w(TAG, "Failed parsing ESPN summary", it)
        }.getOrNull()
    }

    private fun defaultPitchCoords(posRaw: String, index: Int): Pair<Float, Float> {
        val pos = posRaw.uppercase(Locale.ENGLISH)
        return when {
            pos.startsWith("G") -> 50f to 90f
            pos.startsWith("LB") || pos.contains("D-L") && index < 4 -> 18f to 73f
            pos.startsWith("RB") || pos.contains("D-R") && index < 4 -> 82f to 73f
            pos.contains("CD-L") -> 38f to 76f
            pos.contains("CD-R") -> 62f to 76f
            pos.startsWith("CD") || pos.startsWith("D") -> (22f + ((index % 4) * 18f)) to 74f
            pos.startsWith("DM") || pos.startsWith("M") || pos.startsWith("CM") -> (24f + ((index % 3) * 26f)) to 52f
            pos.startsWith("AM") -> 50f to 36f
            pos.startsWith("LW") || pos.startsWith("LF") -> 20f to 30f
            pos.startsWith("RW") || pos.startsWith("RF") -> 80f to 30f
            pos.startsWith("F") || pos.startsWith("ST") -> 50f to 18f
            else -> (20f + ((index % 4) * 20f)) to 45f
        }
    }

    private fun normalizeOppName(name: String): String = name.lowercase(Locale.ENGLISH)
        .replace(Regex("[^a-z0-9\\s]"), " ")
        .replace(Regex("\\b(fc|cf|afc|rcd|real|ac|as|rb|cd|ud|sd|nottm|sporting|atletico|de|la|el|club|united|city|hotspur|albion|hove|wanders|wanderers|rovers|county|town|borough|athletic)\\b"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

    private fun opponentMatches(fHome: String, fAway: String, oHome: String, oAway: String): Boolean {
        val fOpp = if (fHome.contains(CLUB_KEYWORD, true)) fAway else fHome
        val oOpp = if (oHome.contains(CLUB_KEYWORD, true)) oAway else oHome
        if (fOpp.equals(oOpp, ignoreCase = true)) return true
        val fNorm = normalizeOppName(fOpp)
        val oNorm = normalizeOppName(oOpp)
        if (fNorm.length < 3 || oNorm.length < 3) return false
        if (fNorm == oNorm) return true
        val fFirst = fNorm.substringBefore(" ")
        val oFirst = oNorm.substringBefore(" ")
        // Guard against "bayer" vs "bayern" style collisions by requiring full token match or 6+ char prefix
        if (fFirst.length >= 3 && fFirst == oFirst) return true
        return fFirst.length >= 6 && oFirst.length >= 6 && (fNorm.contains(oFirst) || oNorm.contains(fFirst))
    }

    fun applySchedule(feed: BarcelonaFeed, schedule: List<FixtureItem>): BarcelonaFeed {
        if (schedule.isEmpty()) return feed
        val merged = feed.fixtures.toMutableList()
        for (sf in schedule) {
            val idx = merged.indexOfFirst { f ->
                abs(f.kickoffMillis - sf.kickoffMillis) <= 48L * 3_600_000L &&
                    opponentMatches(f.home, f.away, sf.home, sf.away)
            }
            if (idx >= 0) {
                val orig = merged[idx]
                merged[idx] = orig.copy(
                    status = if (sf.status != "NS" || orig.status == "NS") sf.status else orig.status,
                    kickoffMillis = sf.kickoffMillis,
                    dateIST = sf.dateIST,
                    timeIST = sf.timeIST,
                    timeTbc = false,
                    month = sf.month,
                    hs = sf.hs ?: orig.hs,
                    `as` = sf.`as` ?: orig.`as`,
                    res = sf.res ?: orig.res,
                    venue = sf.venue.ifBlank { orig.venue },
                    finishedAtMillis = sf.finishedAtMillis ?: orig.finishedAtMillis,
                    penH = sf.penH ?: orig.penH,
                    penA = sf.penA ?: orig.penA
                )
            } else if (sf.kickoffMillis >= (MatchStateMachine.parseUtcIso("2026-12-01T00:00:00Z") ?: 0L)) {
                merged.add(sf)
            }
        }
        val sorted = merged.sortedBy { it.kickoffMillis }
        val liveForm = computeLastFiveLeagueForm(sorted)
        return feed.copy(
            fixtures = sorted,
            leagueForm = if (liveForm.isNotEmpty()) liveForm else feed.leagueForm
        )
    }

    fun applyHistory(feed: BarcelonaFeed, history: Map<String, FixtureItem>): BarcelonaFeed {
        if (history.isEmpty()) return feed
        val merged = feed.fixtures.toMutableList()
        for (hf in history.values) {
            val idx = merged.indexOfFirst { f ->
                abs(f.kickoffMillis - hf.kickoffMillis) <= 24L * 3_600_000L &&
                    opponentMatches(f.home, f.away, hf.home, hf.away)
            }
            if (idx >= 0) {
                val orig = merged[idx]
                merged[idx] = orig.copy(
                    status = hf.status,
                    hs = hf.hs ?: orig.hs,
                    `as` = hf.`as` ?: orig.`as`,
                    res = hf.res ?: orig.res,
                    scorers = hf.scorers ?: orig.scorers,
                    venue = orig.venue.ifBlank { hf.venue },
                    finishedAtMillis = hf.finishedAtMillis ?: orig.finishedAtMillis,
                    detailId = orig.detailId ?: hf.detailId,
                    penH = hf.penH ?: orig.penH,
                    penA = hf.penA ?: orig.penA
                )
            }
        }
        val sorted = merged.sortedBy { it.kickoffMillis }
        val liveForm = computeLastFiveLeagueForm(sorted)
        return feed.copy(
            fixtures = sorted,
            leagueForm = if (liveForm.isNotEmpty()) liveForm else feed.leagueForm
        )
    }

    fun applyOverlay(feed: BarcelonaFeed, overlay: LiveMatchOverlay?): BarcelonaFeed {
        if (overlay == null) return feed

        val matchIdx = feed.fixtures.indexOfFirst { f ->
            abs(f.kickoffMillis - overlay.kickoffMillis) <= 24L * 3_600_000L &&
                opponentMatches(f.home, f.away, overlay.home, overlay.away)
        }

        val scorerSummary = overlay.events
            .filter { it.type == "goal" }
            .joinToString(", ") { e -> "${e.player.substringAfterLast(' ')} ${e.clockLabel ?: "${e.min}'"}" }
            .ifBlank { null }

        val targetId: String
        val updatedFixtures: List<FixtureItem>
        val syncedFixture: FixtureItem
        if (matchIdx >= 0) {
            val orig = feed.fixtures[matchIdx]
            targetId = orig.id
            val istLabel = MatchStateMachine.formatIstKickoff(overlay.kickoffMillis)
            val merged = orig.copy(
                status = overlay.statusCode,
                kickoffMillis = overlay.kickoffMillis,
                dateIST = istLabel.substringBefore(" ·"),
                timeIST = istLabel.substringAfter(" · "),
                timeTbc = false,
                hs = overlay.scoreH ?: orig.hs,
                `as` = overlay.scoreA ?: orig.`as`,
                res = computeRes(overlay.home, overlay.away, overlay.scoreH, overlay.scoreA, overlay.statusCode, overlay.penH, overlay.penA) ?: orig.res,
                scorers = scorerSummary ?: orig.scorers,
                venue = overlay.venue.ifBlank { orig.venue },
                finishedAtMillis = overlay.finishedAtMillis ?: orig.finishedAtMillis,
                detailId = targetId,
                liveClock = overlay.displayClock,
                statusDetail = overlay.statusDetail,
                penH = overlay.penH ?: orig.penH,
                penA = overlay.penA ?: orig.penA
            )
            syncedFixture = merged
            updatedFixtures = feed.fixtures.toMutableList().also { it[matchIdx] = merged }
        } else {
            targetId = "espn-${overlay.espnEventId}"
            val istLabel = MatchStateMachine.formatIstKickoff(overlay.kickoffMillis)
            val synthesized = FixtureItem(
                id = targetId,
                month = monthLabel(overlay.kickoffMillis),
                status = overlay.statusCode,
                comp = overlay.compName,
                round = overlay.statusDetail ?: "LIVE",
                dateIST = istLabel.substringBefore(" ·"),
                timeIST = istLabel.substringAfter(" · "),
                timeTbc = false,
                home = overlay.home,
                away = overlay.away,
                hs = overlay.scoreH,
                `as` = overlay.scoreA,
                res = computeRes(overlay.home, overlay.away, overlay.scoreH, overlay.scoreA, overlay.statusCode, overlay.penH, overlay.penA),
                venue = overlay.venue,
                scorers = scorerSummary,
                kickoffMillis = overlay.kickoffMillis,
                finishedAtMillis = overlay.finishedAtMillis,
                detailId = targetId,
                liveClock = overlay.displayClock,
                statusDetail = overlay.statusDetail,
                penH = overlay.penH,
                penA = overlay.penA
            )
            syncedFixture = synthesized
            updatedFixtures = feed.fixtures + synthesized
        }

        val existingDetail = feed.matches[targetId]
        val penSuffix = if (overlay.penH != null && overlay.penA != null) " (${overlay.penH}–${overlay.penA} pen)" else ""
        val liveSummary = when (overlay.statusCode) {
            "HT" -> "Half-time (${overlay.displayClock ?: "HT"}): ${overlay.home} ${overlay.scoreH ?: 0}–${overlay.scoreA ?: 0} ${overlay.away}."
            "1H", "2H", "ET", "PEN", "LIVE" -> "Live (${overlay.displayClock ?: overlay.statusCode}): ${overlay.home} ${overlay.scoreH ?: 0}–${overlay.scoreA ?: 0} ${overlay.away}$penSuffix."
            "FT", "AET", "PEN_FT" -> "Full-time: ${overlay.home} ${overlay.scoreH ?: 0}–${overlay.scoreA ?: 0} ${overlay.away}$penSuffix."
            else -> existingDetail?.summary ?: "Synced live via ESPN. Kickoff ${syncedFixture.dateIST} · ${syncedFixture.timeIST}."
        }
        val mergedDetail = MatchDetail(
            id = targetId,
            status = overlay.statusCode,
            comp = existingDetail?.comp ?: overlay.compName,
            round = existingDetail?.round ?: overlay.statusDetail.orEmpty(),
            dateIST = syncedFixture.dateIST,
            timeIST = syncedFixture.timeIST,
            localTime = existingDetail?.localTime ?: "",
            venue = overlay.venue.ifBlank { existingDetail?.venue.orEmpty() },
            attendance = overlay.attendance.ifBlank { existingDetail?.attendance.orEmpty() },
            referee = overlay.referee.ifBlank { existingDetail?.referee.orEmpty() },
            kit = existingDetail?.kit ?: "Club Kit",
            home = overlay.home,
            away = overlay.away,
            scoreH = overlay.scoreH ?: existingDetail?.scoreH,
            scoreA = overlay.scoreA ?: existingDetail?.scoreA,
            ht = overlay.htScore ?: existingDetail?.ht,
            summary = liveSummary,
            homeFormation = overlay.homeFormation.ifBlank { existingDetail?.homeFormation.orEmpty() },
            awayFormation = overlay.awayFormation.ifBlank { existingDetail?.awayFormation.orEmpty() },
            homeCoach = existingDetail?.homeCoach.orEmpty(),
            awayCoach = existingDetail?.awayCoach.orEmpty(),
            potm = existingDetail?.potm,
            events = if (overlay.events.isNotEmpty()) overlay.events else existingDetail?.events.orEmpty(),
            commentary = if (overlay.commentary.isNotEmpty()) overlay.commentary else existingDetail?.commentary.orEmpty(),
            momentum = existingDetail?.momentum ?: emptyList(),
            stats = if (overlay.stats.isNotEmpty()) overlay.stats else existingDetail?.stats.orEmpty(),
            homeXI = if (overlay.homeXI.isNotEmpty()) overlay.homeXI else existingDetail?.homeXI.orEmpty(),
            awayXI = if (overlay.awayXI.isNotEmpty()) overlay.awayXI else existingDetail?.awayXI.orEmpty(),
            homeSubs = if (overlay.homeSubs.isNotEmpty()) overlay.homeSubs else existingDetail?.homeSubs.orEmpty(),
            awaySubs = if (overlay.awaySubs.isNotEmpty()) overlay.awaySubs else existingDetail?.awaySubs.orEmpty(),
            h2h = existingDetail?.h2h ?: H2HInfo("Head to Head", 0, 0, 0, emptyList()),
            shots = existingDetail?.shots ?: emptyList(),
            liveClock = overlay.displayClock,
            statusDetail = overlay.statusDetail,
            lastLiveSyncMillis = overlay.fetchedAtMillis,
            kickoffMillis = overlay.kickoffMillis,
            penH = overlay.penH ?: existingDetail?.penH,
            penA = overlay.penA ?: existingDetail?.penA
        )

        val updatedMatches = feed.matches.toMutableMap().also { it[targetId] = mergedDetail }
        val liveForm = computeLastFiveLeagueForm(updatedFixtures)
        return feed.copy(
            fixtures = updatedFixtures.sortedBy { it.kickoffMillis },
            matches = updatedMatches,
            leagueForm = if (liveForm.isNotEmpty()) liveForm else feed.leagueForm
        )
    }

    /**
     * Ensures every fixture has a MatchDetail entry and keeps rescheduled IST kickoff/venue/score
     * synchronized between Fixtures and Match Center so tapping ANY fixture or widget never falls
     * back to a stale match (such as Sunderland after rolling over to Brighton).
     */
    fun ensureMatchDetails(feed: BarcelonaFeed): BarcelonaFeed {
        val updatedMatches = feed.matches.toMutableMap()
        val updatedFixtures = feed.fixtures.map { f ->
            val existing = updatedMatches[f.id]
            val target = if (existing == null) {
                val summaryText = when (f.status.uppercase(Locale.ENGLISH)) {
                    "POSTP" -> "Match postponed. New date & IST kickoff will sync automatically once confirmed."
                    "CANC", "ABD" -> "Match cancelled or abandoned."
                    in MatchStateMachine.FINISHED_CODES -> "Final score: ${f.home} ${f.scoreText} ${f.away}."
                    else -> "Upcoming ${f.comp} fixture. Live lineups, commentary, and stats sync automatically at kickoff."
                }
                MatchDetail(
                    id = f.id,
                    status = f.status,
                    comp = f.comp,
                    round = f.round,
                    dateIST = f.dateIST,
                    timeIST = f.timeIST,
                    localTime = if (f.timeTbc) "Time TBC" else "IST",
                    venue = f.venue,
                    attendance = "",
                    referee = "",
                    kit = "Club Kit",
                    home = f.home,
                    away = f.away,
                    scoreH = f.hs,
                    scoreA = f.`as`,
                    ht = null,
                    summary = summaryText,
                    homeFormation = "",
                    awayFormation = "",
                    homeCoach = if (f.home.contains(CLUB_KEYWORD, true)) feed.coach else "",
                    awayCoach = if (f.away.contains(CLUB_KEYWORD, true)) feed.coach else "",
                    potm = null,
                    events = emptyList(),
                    commentary = emptyList(),
                    momentum = emptyList(),
                    stats = emptyList(),
                    homeXI = emptyList(),
                    awayXI = emptyList(),
                    homeSubs = emptyList(),
                    awaySubs = emptyList(),
                    h2h = H2HInfo("Head to Head", 0, 0, 0, emptyList()),
                    shots = emptyList(),
                    liveClock = f.liveClock,
                    statusDetail = f.statusDetail,
                    kickoffMillis = f.kickoffMillis,
                    penH = f.penH,
                    penA = f.penA
                )
            } else {
                existing.copy(
                    status = if (f.status != "NS" || existing.status == "NS") f.status else existing.status,
                    dateIST = f.dateIST,
                    timeIST = f.timeIST,
                    venue = f.venue.ifBlank { existing.venue },
                    scoreH = f.hs ?: existing.scoreH,
                    scoreA = f.`as` ?: existing.scoreA,
                    kickoffMillis = f.kickoffMillis.takeIf { it > 0L } ?: existing.kickoffMillis,
                    penH = f.penH ?: existing.penH,
                    penA = f.penA ?: existing.penA
                )
            }
            updatedMatches[f.id] = target
            if (f.detailId == null) f.copy(detailId = f.id) else f
        }
        return feed.copy(fixtures = updatedFixtures, matches = updatedMatches)
    }

    fun computeLastFiveLeagueForm(fixtures: List<FixtureItem>): List<String> {
        return fixtures
            .filter {
                it.comp.equals(DOMESTIC_LEAGUE, ignoreCase = true) &&
                    it.status.uppercase(Locale.ENGLISH) in MatchStateMachine.FINISHED_CODES &&
                    !it.res.isNullOrBlank()
            }
            .sortedBy { it.kickoffMillis }
            .takeLast(5)
            .map { it.res!!.uppercase(Locale.ENGLISH) }
    }

    fun computeGapText(pos: Int, pts: Int, sortedRows: List<StandingRow>): String {
        if (sortedRows.size < 2) return ""
        return when {
            pos == 1 -> "+${pts - sortedRows[1].pts} lead"
            pos >= 14 && sortedRows.size >= 18 -> {
                val safeLine = if (pos <= 17) sortedRows[17] else sortedRows[16]
                val diff = pts - safeLine.pts
                val target = if (pos <= 17) "18th" else "17th"
                val sign = if (diff >= 0) "+" else ""
                "$sign$diff vs $target"
            }
            else -> {
                val diff = pts - sortedRows[0].pts
                "$diff vs 1st"
            }
        }
    }

    fun loadCachedStandings(context: Context): LiveStandingsOverlay? {
        cachedStandings?.let { return it }
        return runCatching {
            val f = File(context.applicationContext.filesDir, STANDINGS_CACHE_FILE)
            if (!f.exists() || f.length() < 40) return null
            val wrapper = JSONObject(f.readText())
            val leagueJson = wrapper.optString("leagueJson")
            val uclJson = wrapper.optString("uclJson").ifBlank { null }
            val fetchedAt = wrapper.optLong("fetchedAtMillis", 0L)
            if (leagueJson.isBlank()) return null
            val parsed = parseStandingsJson(leagueJson, uclJson, fetchedAt)
            cachedStandings = parsed
            parsed
        }.onFailure {
            Log.w(TAG, "Failed reading cached standings overlay", it)
        }.getOrNull()
    }

    suspend fun refreshStandings(
        context: Context,
        minIntervalMs: Long = 120_000L
    ): Result<LiveStandingsOverlay?> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (now - lastStandingsAttemptMillis < minIntervalMs && cachedStandings != null) {
            return@withContext Result.success(cachedStandings)
        }
        lastStandingsAttemptMillis = now

        runCatching {
            val leagueJson = httpGet("https://site.api.espn.com/apis/v2/sports/soccer/$DOMESTIC_SLUG/standings")
            val uclJson = runCatching {
                httpGet("https://site.api.espn.com/apis/v2/sports/soccer/uefa.champions/standings")
            }.getOrNull()
            val fetchedNow = System.currentTimeMillis()
            val parsed = parseStandingsJson(leagueJson, uclJson, fetchedNow) ?: return@runCatching cachedStandings
            val wrapper = JSONObject().apply {
                put("fetchedAtMillis", fetchedNow)
                put("leagueJson", leagueJson)
                if (uclJson != null) put("uclJson", uclJson)
            }
            File(context.applicationContext.filesDir, STANDINGS_CACHE_FILE).writeText(wrapper.toString())
            cachedStandings = parsed
            isOfflineError = false
            parsed
        }.onFailure {
            isOfflineError = true
        }
    }

    private fun parseStandingsTable(rawJson: String?, includeGoals: Boolean): Triple<List<StandingRow>, JSONObject?, String?> {
        if (rawJson.isNullOrBlank()) return Triple(emptyList(), null, null)
        return runCatching {
            val root = JSONObject(rawJson)
            val entries = root.optJSONArray("children")
                ?.optJSONObject(0)
                ?.optJSONObject("standings")
                ?.optJSONArray("entries") ?: return Triple(emptyList(), null, null)
            val rows = mutableListOf<StandingRow>()
            var clubStats: JSONObject? = null
            var clubStreak: String? = null
            for (i in 0 until entries.length()) {
                val e = entries.optJSONObject(i) ?: continue
                val teamObj = e.optJSONObject("team") ?: continue
                val tid = teamObj.optString("id")
                val teamName = teamObj.optString("displayName")
                val statsMap = mutableMapOf<String, String>()
                val statsArr = e.optJSONArray("stats") ?: JSONArray()
                for (j in 0 until statsArr.length()) {
                    val s = statsArr.optJSONObject(j) ?: continue
                    statsMap[s.optString("name")] = s.optString("displayValue")
                }
                val pos = statsMap["rank"]?.toIntOrNull() ?: (i + 1)
                val p = statsMap["gamesPlayed"]?.toIntOrNull() ?: 0
                val w = statsMap["wins"]?.toIntOrNull() ?: 0
                val d = statsMap["ties"]?.toIntOrNull() ?: 0
                val l = statsMap["losses"]?.toIntOrNull() ?: 0
                val gf = statsMap["pointsFor"]?.toIntOrNull()
                val ga = statsMap["pointsAgainst"]?.toIntOrNull()
                val gd = statsMap["pointDifferential"] ?: "0"
                val pts = statsMap["points"]?.toIntOrNull() ?: 0
                val noteDesc = e.optJSONObject("note")?.optString("description")?.takeIf { it.isNotBlank() }
                val zone = when {
                    noteDesc?.contains("Champions League", true) == true -> "ucl"
                    noteDesc?.contains("Europa", true) == true -> "uel"
                    noteDesc?.contains("Relegation", true) == true -> "rel"
                    else -> null
                }
                rows.add(
                    StandingRow(
                        pos = pos, team = teamName, p = p, w = w, d = d, l = l,
                        gf = if (includeGoals) gf else null, ga = if (includeGoals) ga else null,
                        gd = gd, pts = pts, form = emptyList(), zone = zone, note = noteDesc
                    )
                )
                if (tid == TEAM_ID || teamName.contains(CLUB_KEYWORD, ignoreCase = true)) {
                    clubStats = JSONObject().apply {
                        put("pos", pos)
                        put("pts", pts)
                    }
                    clubStreak = "${w}W ${d}D ${l}L"
                }
            }
            Triple(rows.sortedBy { it.pos }, clubStats, clubStreak)
        }.getOrDefault(Triple(emptyList(), null, null))
    }

    fun parseStandingsJson(leagueJson: String, uclJson: String?, fetchedAtMillis: Long): LiveStandingsOverlay? {
        val (leagueRows, clubLeague, streak) = parseStandingsTable(leagueJson, includeGoals = true)
        if (leagueRows.isEmpty()) return null
        val (uclRows, clubUcl, _) = parseStandingsTable(uclJson, includeGoals = false)
        val lPos = clubLeague?.optInt("pos")
        val lPts = clubLeague?.optInt("pts")
        val gap = if (lPos != null && lPts != null) computeGapText(lPos, lPts, leagueRows) else null
        return LiveStandingsOverlay(
            leagueTable = leagueRows,
            leaguePos = lPos,
            leaguePts = lPts,
            leagueGap = gap?.ifBlank { null },
            streakText = streak,
            uclTable = uclRows,
            uclPos = clubUcl?.optInt("pos"),
            uclPts = clubUcl?.optInt("pts"),
            fetchedAtMillis = fetchedAtMillis
        )
    }

    fun applyStandings(feed: BarcelonaFeed, standings: LiveStandingsOverlay?): BarcelonaFeed {
        if (standings == null) return feed
        val form = computeLastFiveLeagueForm(feed.fixtures).ifEmpty { feed.leagueForm }
        val updatedLeagueTable = if (standings.leagueTable.isNotEmpty()) {
            standings.leagueTable.map { row ->
                if (row.team.contains(CLUB_KEYWORD, ignoreCase = true)) row.copy(form = form) else row
            }
        } else feed.leagueTable
        val updatedUclTable = if (standings.uclTable.isNotEmpty()) standings.uclTable else feed.uclTable
        return feed.copy(
            leaguePos = standings.leaguePos ?: feed.leaguePos,
            leaguePts = standings.leaguePts ?: feed.leaguePts,
            leagueGap = standings.leagueGap ?: feed.leagueGap,
            leagueForm = form,
            streakText = standings.streakText ?: feed.streakText,
            leagueTable = updatedLeagueTable,
            uclPos = standings.uclPos ?: feed.uclPos,
            uclPts = standings.uclPts ?: feed.uclPts,
            uclTable = updatedUclTable
        )
    }

    private fun fixtureToCacheJson(f: FixtureItem): JSONObject = JSONObject().apply {
        put("id", f.id); put("month", f.month); put("status", f.status); put("comp", f.comp)
        put("round", f.round); put("dateIST", f.dateIST); put("timeIST", f.timeIST); put("timeTbc", f.timeTbc)
        put("home", f.home); put("away", f.away)
        if (f.hs != null) put("hs", f.hs)
        if (f.`as` != null) put("as", f.`as`)
        if (f.res != null) put("res", f.res)
        put("venue", f.venue)
        if (f.scorers != null) put("scorers", f.scorers)
        put("kickoffMillis", f.kickoffMillis)
        if (f.finishedAtMillis != null) put("finishedAtMillis", f.finishedAtMillis)
        if (f.detailId != null) put("detailId", f.detailId)
        if (f.liveClock != null) put("liveClock", f.liveClock)
        if (f.statusDetail != null) put("statusDetail", f.statusDetail)
        if (f.penH != null) put("penH", f.penH)
        if (f.penA != null) put("penA", f.penA)
    }

    private fun fixtureFromCacheJson(o: JSONObject): FixtureItem = FixtureItem(
        id = o.optString("id"),
        month = o.optString("month"),
        status = o.optString("status", "NS"),
        comp = o.optString("comp"),
        round = o.optString("round"),
        dateIST = o.optString("dateIST"),
        timeIST = o.optString("timeIST"),
        timeTbc = o.optBoolean("timeTbc", false),
        home = o.optString("home"),
        away = o.optString("away"),
        hs = if (o.has("hs") && !o.isNull("hs")) o.optInt("hs") else null,
        `as` = if (o.has("as") && !o.isNull("as")) o.optInt("as") else null,
        res = if (o.has("res") && !o.isNull("res")) o.optString("res") else null,
        venue = o.optString("venue"),
        scorers = if (o.has("scorers") && !o.isNull("scorers")) o.optString("scorers") else null,
        kickoffMillis = o.optLong("kickoffMillis", 0L),
        finishedAtMillis = if (o.has("finishedAtMillis") && !o.isNull("finishedAtMillis")) o.optLong("finishedAtMillis") else null,
        detailId = if (o.has("detailId") && !o.isNull("detailId")) o.optString("detailId") else null,
        liveClock = if (o.has("liveClock") && !o.isNull("liveClock")) o.optString("liveClock") else null,
        statusDetail = if (o.has("statusDetail") && !o.isNull("statusDetail")) o.optString("statusDetail") else null,
        penH = if (o.has("penH") && !o.isNull("penH")) o.optInt("penH") else null,
        penA = if (o.has("penA") && !o.isNull("penA")) o.optInt("penA") else null
    )

    private fun computeRes(
        home: String,
        away: String,
        hs: Int?,
        `as`: Int?,
        status: String,
        penH: Int? = null,
        penA: Int? = null
    ): String? {
        if (hs == null || `as` == null || status !in MatchStateMachine.FINISHED_CODES) return null
        val isHome = home.contains(CLUB_KEYWORD, ignoreCase = true)
        val our = if (isHome) hs else `as`
        val opp = if (isHome) `as` else hs
        if (our == opp && status == "PEN_FT" && penH != null && penA != null) {
            val op = if (isHome) penH else penA
            val tp = if (isHome) penA else penH
            if (op != tp) return if (op > tp) "W" else "L"
        }
        return when {
            our > opp -> "W"
            our == opp -> "D"
            else -> "L"
        }
    }
}
