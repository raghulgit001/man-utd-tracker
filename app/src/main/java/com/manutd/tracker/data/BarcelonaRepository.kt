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

object ClubRepository {
    private const val TAG = "ClubRepo"
    private const val CACHE_FILE = "live_feed_cache.json"
    private const val REMOTE_FEED_URL =
        "https://raw.githubusercontent.com/raghulgit001/man-utd-tracker/main/data/live_feed.json"
    private const val RELEASES_API_URL =
        "https://api.github.com/repos/raghulgit001/man-utd-tracker/releases/latest"

    @Volatile
    private var cachedFeed: BarcelonaFeed? = null

    fun loadFeed(context: Context, forceReload: Boolean = false): BarcelonaFeed {
        val appContext = context.applicationContext
        val base = if (!forceReload && cachedFeed != null) {
            cachedFeed!!
        } else {
            val cacheFile = File(appContext.filesDir, CACHE_FILE)
            val raw = try {
                if (cacheFile.exists() && cacheFile.length() > 100) {
                    cacheFile.readText()
                } else {
                    appContext.assets.open("club_data.json").bufferedReader().use { it.readText() }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Reading cache failed, falling back to asset", e)
                appContext.assets.open("club_data.json").bufferedReader().use { it.readText() }
            }
            val parsed = parseFeed(raw)
            cachedFeed = parsed
            parsed
        }
        val schedule = LiveMatchClient.loadCachedSchedule(appContext)
        val history = LiveMatchClient.loadCachedHistory(appContext)
        val overlay = LiveMatchClient.loadCachedOverlay(appContext)
        val standings = LiveMatchClient.loadCachedStandings(appContext)
        return LiveMatchClient.ensureMatchDetails(
            LiveMatchClient.applyStandings(
                LiveMatchClient.applyOverlay(
                    LiveMatchClient.applyHistory(
                        LiveMatchClient.applySchedule(base, schedule),
                        history
                    ),
                    overlay
                ),
                standings
            )
        )
    }

    suspend fun refreshFromRemote(context: Context): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL(REMOTE_FEED_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("User-Agent", "ManUtdTracker-Android/1.0")
            }
            if (conn.responseCode != 200) error("HTTP ${conn.responseCode}")
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val parsed = parseFeed(body) // Validate before saving!
            File(context.applicationContext.filesDir, CACHE_FILE).writeText(body)
            cachedFeed = parsed
            val stamp = "Synced · feed ${parsed.version.take(10)}"
            WidgetPrefs.setLastSyncLabel(context, stamp)
            stamp
        }
    }

    data class ReleaseInfo(val tag: String, val apkUrl: String, val pageUrl: String)

    suspend fun checkLatestRelease(): Result<ReleaseInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL(RELEASES_API_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "ManUtdTracker-Android/1.0")
            }
            if (conn.responseCode != 200) error("HTTP ${conn.responseCode}")
            val obj = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val tag = obj.optString("tag_name", "latest")
            val pageUrl = obj.optString("html_url", "https://github.com/raghulgit001/man-utd-tracker/releases")
            val assets = obj.optJSONArray("assets") ?: JSONArray()
            var apkUrl = pageUrl
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                if (a.optString("name").endsWith(".apk")) {
                    apkUrl = a.optString("browser_download_url", pageUrl)
                    break
                }
            }
            ReleaseInfo(tag, apkUrl, pageUrl)
        }
    }

    fun parseFeed(raw: String): BarcelonaFeed {
        val root = JSONObject(raw)

        val broadcast = mutableMapOf<String, String>()
        root.optJSONObject("broadcastIndia")?.let { bo ->
            bo.keys().forEach { k -> broadcast[k] = bo.optString(k) }
        }

        val availability = root.optJSONArray("availability").toList { o ->
            AvailabilityNote(o.optString("name"), o.optString("status"), o.optString("note"))
        }

        val fixtures = root.optJSONArray("fixtures").toList { o ->
            val koStr = o.optString("kickoffUtc")
            val koMs = MatchStateMachine.parseUtcIso(koStr) ?: 0L
            val finMs = if (o.isNull("finishedAtUtc")) null else MatchStateMachine.parseUtcIso(o.optString("finishedAtUtc"))
            FixtureItem(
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
                hs = if (o.isNull("hs")) null else o.optInt("hs"),
                `as` = if (o.isNull("as")) null else o.optInt("as"),
                res = if (o.isNull("res")) null else o.optString("res"),
                venue = o.optString("venue"),
                scorers = if (o.isNull("scorers")) null else o.optString("scorers"),
                kickoffMillis = koMs,
                finishedAtMillis = finMs,
                detailId = if (o.isNull("detailId")) null else o.optString("detailId")
            )
        }

        val matches = mutableMapOf<String, MatchDetail>()
        root.optJSONObject("matches")?.let { mo ->
            mo.keys().forEach { key ->
                matches[key] = parseMatch(mo.getJSONObject(key))
            }
        }

        val league = root.optJSONArray("leagueTable").toList { o ->
            StandingRow(
                pos = o.optInt("pos"),
                team = o.optString("team"),
                p = o.optInt("p"),
                w = o.optInt("w"),
                d = o.optInt("d"),
                l = o.optInt("l"),
                gf = if (o.has("gf") && !o.isNull("gf")) o.optInt("gf") else null,
                ga = if (o.has("ga") && !o.isNull("ga")) o.optInt("ga") else null,
                gd = o.optString("gd"),
                pts = o.optInt("pts"),
                form = o.optJSONArray("form").toStringList(),
                zone = if (o.has("zone") && !o.isNull("zone")) o.optString("zone") else null,
                note = if (o.has("note") && !o.isNull("note")) o.optString("note") else null
            )
        }

        val ucl = root.optJSONArray("uclTable").toList { o ->
            StandingRow(
                pos = o.optInt("pos"),
                team = o.optString("team"),
                p = o.optInt("p"),
                w = o.optInt("w"),
                d = o.optInt("d"),
                l = o.optInt("l"),
                gf = null,
                ga = null,
                gd = o.optString("gd"),
                pts = o.optInt("pts"),
                form = emptyList(),
                zone = if (o.has("zone") && !o.isNull("zone")) o.optString("zone") else null,
                note = if (o.has("note") && !o.isNull("note")) o.optString("note") else null
            )
        }

        val squad = root.optJSONArray("squad").toList { o ->
            SquadPlayer(
                num = o.optInt("num"),
                name = o.optString("name"),
                pos = o.optString("pos"),
                nat = o.optString("nat"),
                age = o.optInt("age"),
                apps = o.optInt("apps"),
                goals = o.optInt("goals"),
                ends = o.optInt("ends"),
                note = o.optString("note")
            )
        }

        val leaders = root.optJSONArray("leaders").toList { o ->
            LeaderItem(o.optString("title"), o.optString("name"), o.optString("value"), o.optString("sub"))
        }

        val yearStats = root.optJSONArray("yearStats").toList { o ->
            YearStat(o.optString("label"), o.optString("value"))
        }

        val newsTicker = root.optJSONArray("newsTicker").toList { o ->
            NewsTickerItem(
                id = o.optString("id", ""),
                tag = o.optString("tag", "NEWS"),
                headline = o.optString("headline"),
                source = o.optString("source", "Manchester United"),
                url = o.optString("url", "https://www.manutd.com/en/news"),
                journalist = o.optString("journalist", ""),
                tier = o.optInt("tier", 2),
                publishedAtUtc = o.optString("publishedAtUtc", ""),
                isBreaking = o.optBoolean("isBreaking", false)
            )
        }.filter { it.headline.isNotBlank() && it.url.startsWith("http") }

        val transferWindows = root.optJSONArray("transferWindows").toList { o ->
            TransferWindowDef(
                name = o.optString("name", "Transfer Window"),
                leagueLabel = o.optString("leagueLabel", "Premier League"),
                opensAtUtc = o.optString("opensAtUtc", ""),
                closesAtUtc = o.optString("closesAtUtc", ""),
                tbc = o.optBoolean("tbc", false)
            )
        }.filter { it.opensAtUtc.isNotBlank() && it.closesAtUtc.isNotBlank() }
            .ifEmpty { TransferWindowManager.DEFAULT_WINDOWS }

        return BarcelonaFeed(
            version = root.optString("version", "2026-12-29"),
            season = root.optString("season", "2026–27"),
            coach = root.optString("coach", "Mauricio Pochettino"),
            streakText = root.optString("streakText", "3W 5D 9L"),
            leaguePos = root.optInt("leaguePos", 17),
            leaguePts = root.optInt("leaguePts", 14),
            leagueGap = root.optString("leagueGap", "+1 vs 18th"),
            leagueForm = root.optJSONArray("leagueForm").toStringList(),
            uclPos = root.optInt("uclPos", 20),
            uclPts = root.optInt("uclPts", 8),
            uclPhase = root.optString("uclPhase", "LEAGUE"),
            uclStatusText = root.optString("uclStatusText", ""),
            cup1Status = root.optString("cup1Status", "Round of 16"),
            cup1Note = root.optString("cup1Note", "Away at Stamford Bridge"),
            cup2Status = root.optString("cup2Status", "Out (R3)"),
            cup2Note = root.optString("cup2Note", "Lost 2–3 vs Brighton"),
            uclExitedAtUtc = if (root.isNull("uclExitedAtUtc")) null else root.optString("uclExitedAtUtc").ifBlank { null },
            cup1ExitedAtUtc = if (root.isNull("cup1ExitedAtUtc")) null else root.optString("cup1ExitedAtUtc").ifBlank { null },
            cup2ExitedAtUtc = if (root.isNull("cup2ExitedAtUtc")) null else root.optString("cup2ExitedAtUtc").ifBlank { null },
            newsUpdatedAtUtc = root.optString("newsUpdatedAtUtc", ""),
            newsTicker = newsTicker,
            transferWindows = transferWindows,
            broadcastIndia = broadcast,
            availability = availability,
            matches = matches,
            fixtures = fixtures,
            leagueTable = league,
            uclTable = ucl,
            squad = squad,
            leaders = leaders,
            yearStats = yearStats
        )
    }

    private fun parseMatch(o: JSONObject): MatchDetail {
        val potm = o.optJSONObject("potm")?.let {
            PotmInfo(it.optInt("num"), it.optString("name"), it.optString("team"), it.optDouble("rating"), it.optString("note"))
        }
        val events = o.optJSONArray("events").toList { e ->
            MatchEvent(e.optInt("min"), e.optString("type"), e.optString("team"), e.optString("player"), e.optString("detail"), if (e.isNull("score")) null else e.optString("score"))
        }
        val comm = o.optJSONArray("commentary").toList { c ->
            CommentaryLine(c.optInt("min"), c.optString("cat"), c.optString("text"))
        }
        val momentum = mutableListOf<Int>()
        o.optJSONArray("momentum")?.let { ma ->
            for (i in 0 until ma.length()) momentum.add(ma.optInt(i))
        }
        val stats = o.optJSONArray("stats").toList { g ->
            val items = g.optJSONArray("items").toList { s ->
                StatRow(s.optString("label"), s.optDouble("h"), s.optDouble("a"), s.optString("fmt"), s.optBoolean("inv", false))
            }
            StatGroup(g.optString("group"), items)
        }
        val parseXI: (String) -> List<LineupPlayer> = { k ->
            o.optJSONArray(k).toList { p ->
                val map = mutableMapOf<String, String>()
                p.optJSONObject("stats")?.let { st -> st.keys().forEach { sk -> map[sk] = st.opt(sk)?.toString() ?: "" } }
                LineupPlayer(
                    num = p.optInt("num"),
                    name = p.optString("name"),
                    pos = p.optString("pos"),
                    rating = if (p.has("rating") && !p.isNull("rating")) p.optDouble("rating") else null,
                    x = p.optDouble("x", 50.0).toFloat(),
                    y = p.optDouble("y", 50.0).toFloat(),
                    tags = p.optJSONArray("tags").toStringList(),
                    potm = p.optBoolean("potm", false),
                    stats = map
                )
            }
        }
        val parseSubs: (String) -> List<BenchPlayer> = { k ->
            o.optJSONArray(k).toList { s ->
                BenchPlayer(
                    num = s.optInt("num"),
                    name = s.optString("name"),
                    pos = s.optString("pos"),
                    rating = if (s.has("rating") && !s.isNull("rating")) s.optDouble("rating") else null,
                    inMin = if (s.isNull("inMin")) null else s.optString("inMin"),
                    note = s.optString("note")
                )
            }
        }
        val h2hObj = o.optJSONObject("h2h")
        val h2h = H2HInfo(
            title = h2hObj?.optString("title") ?: "Head to Head",
            w = h2hObj?.optInt("w") ?: 0,
            d = h2hObj?.optInt("d") ?: 0,
            l = h2hObj?.optInt("l") ?: 0,
            recent = h2hObj?.optJSONArray("recent").toList { r ->
                H2HMatch(r.optString("comp"), r.optString("home"), r.optInt("hs"), r.optInt("as"), r.optString("away"), r.optString("res"))
            }
        )
        val shots = o.optJSONArray("shots").toList { s ->
            ShotPoint(s.optDouble("x").toFloat(), s.optDouble("y").toFloat(), s.optDouble("xg").toFloat(), s.optString("outcome"), s.optString("player"))
        }
        return MatchDetail(
            id = o.optString("id"),
            status = o.optString("status"),
            comp = o.optString("comp"),
            round = o.optString("round"),
            dateIST = o.optString("dateIST"),
            timeIST = o.optString("timeIST"),
            localTime = o.optString("localTime"),
            venue = o.optString("venue"),
            attendance = o.optString("attendance"),
            referee = o.optString("referee"),
            kit = o.optString("kit", "Home Red Devils"),
            home = o.optString("home"),
            away = o.optString("away"),
            scoreH = if (o.isNull("scoreH")) null else o.optInt("scoreH"),
            scoreA = if (o.isNull("scoreA")) null else o.optInt("scoreA"),
            ht = if (o.isNull("ht")) null else o.optString("ht"),
            summary = o.optString("summary"),
            homeFormation = o.optString("homeFormation"),
            awayFormation = o.optString("awayFormation"),
            homeCoach = o.optString("homeCoach"),
            awayCoach = o.optString("awayCoach"),
            potm = potm,
            events = events,
            commentary = comm,
            momentum = momentum,
            stats = stats,
            homeXI = parseXI("homeXI"),
            awayXI = parseXI("awayXI"),
            homeSubs = parseSubs("homeSubs"),
            awaySubs = parseSubs("awaySubs"),
            h2h = h2h,
            shots = shots
        )
    }

    private fun <T> JSONArray?.toList(mapper: (JSONObject) -> T): List<T> {
        if (this == null) return emptyList()
        val out = mutableListOf<T>()
        for (i in 0 until length()) {
            optJSONObject(i)?.let { out.add(mapper(it)) }
        }
        return out
    }

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        val out = mutableListOf<String>()
        for (i in 0 until length()) out.add(optString(i))
        return out
    }
}
