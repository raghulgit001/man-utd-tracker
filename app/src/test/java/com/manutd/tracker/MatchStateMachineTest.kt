package com.manutd.tracker

import com.manutd.tracker.data.BarcelonaFeed
import com.manutd.tracker.data.DemoPhase
import com.manutd.tracker.data.FixtureItem
import com.manutd.tracker.data.MatchStateMachine
import com.manutd.tracker.data.WidgetMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MatchStateMachineTest {

    private val sunKo = MatchStateMachine.parseUtcIso("2026-12-30T19:30:00Z")!!
    private val bhaKo = MatchStateMachine.parseUtcIso("2027-01-02T15:00:00Z")!!

    private fun sampleFixtures() = listOf(
        FixtureItem(
            id = "mun-sun", month = "December 2026", status = "NS", comp = "Premier League",
            round = "MW18", dateIST = "Thu, 31 Dec 2026", timeIST = "01:00 AM IST", timeTbc = false,
            home = "Manchester United", away = "Sunderland", hs = null, `as` = null, res = null,
            venue = "Old Trafford", scorers = null, kickoffMillis = sunKo, finishedAtMillis = null,
            detailId = "mun-sun"
        ),
        FixtureItem(
            id = "bha-mun", month = "January 2027", status = "NS", comp = "Premier League",
            round = "MW19", dateIST = "Sat, 02 Jan 2027", timeIST = "08:30 PM IST", timeTbc = false,
            home = "Brighton", away = "Manchester United", hs = null, `as` = null, res = null,
            venue = "Amex Stadium", scorers = null, kickoffMillis = bhaKo, finishedAtMillis = null,
            detailId = "mun-sun"
        )
    )

    @Test
    fun preMatchShowsCountdown() {
        val state = MatchStateMachine.resolveWidgetState(sampleFixtures(), sunKo - 3_600_000L)
        assertNotNull(state)
        assertEquals(WidgetMode.COUNTDOWN, state!!.mode)
        assertEquals("mun-sun", state.fixture.id)
    }

    @Test
    fun extraTimeHoldsResult24hFromActualFinish() {
        val actualFinish = sunKo + 170L * 60_000L
        val fixtures = listOf(
            sampleFixtures()[0].copy(status = "AET", hs = 2, `as` = 1, finishedAtMillis = actualFinish),
            sampleFixtures()[1]
        )
        val holdState = MatchStateMachine.resolveWidgetState(fixtures, actualFinish + 23L * 3_600_000L + 59L * 60_000L)
        assertEquals(WidgetMode.RESULT_HOLD, holdState!!.mode)
        assertEquals("mun-sun", holdState.fixture.id)
        assertTrue(holdState.statusText.contains("WIN"))

        val nextState = MatchStateMachine.resolveWidgetState(fixtures, actualFinish + 24L * 3_600_000L + 60_000L)
        assertEquals(WidgetMode.COUNTDOWN, nextState!!.mode)
        assertEquals("bha-mun", nextState.fixture.id)
    }

    @Test
    fun postponedMatchIsSkipped() {
        val fixtures = listOf(
            sampleFixtures()[0].copy(status = "POSTP"),
            sampleFixtures()[1]
        )
        val state = MatchStateMachine.resolveWidgetState(fixtures, sunKo - 60_000L)
        assertEquals("bha-mun", state!!.fixture.id)
    }

    @Test
    fun istMidnightConversionIsCorrect() {
        val formatted = MatchStateMachine.formatIstKickoff(sunKo, false)
        assertTrue("Expected 31 Dec and 1:00 in '$formatted'", formatted.contains("31 Dec") && formatted.contains("1:00"))
    }

    @Test
    fun demoOverridesWork() {
        val live = MatchStateMachine.resolveWidgetState(sampleFixtures(), sunKo - 10_000L, DemoPhase.LIVE)
        assertEquals(WidgetMode.LIVE, live!!.mode)
        assertTrue(live.isDemo)
        val after = MatchStateMachine.resolveWidgetState(sampleFixtures(), sunKo - 10_000L, DemoPhase.AFTER)
        assertEquals("bha-mun", after!!.fixture.id)
    }

    @Test
    fun uclWidgetTextSwitchesAfterLeaguePhase() {
        val base = BarcelonaFeed(
            version = "2026-12-28", season = "2026–27", coach = "Mauricio Pochettino", streakText = "3W 5D 9L",
            leaguePos = 17, leaguePts = 14, leagueGap = "+1 vs 18th", leagueForm = listOf("L", "W", "L", "L", "W"),
            uclPos = 20, uclPts = 8, uclPhase = "LEAGUE", uclStatusText = "",
            broadcastIndia = emptyMap(), availability = emptyList(), matches = emptyMap(),
            fixtures = emptyList(), leagueTable = emptyList(), uclTable = emptyList(),
            squad = emptyList(), leaders = emptyList(), yearStats = emptyList()
        )
        assertEquals("#20 · 8 pts", base.uclWidgetText)
        assertEquals("PLAYOFF", base.copy(uclPhase = "PLAYOFF").uclWidgetText)
        assertEquals("R16 vs BAY", base.copy(uclPhase = "R16", uclStatusText = "R16 vs BAY").uclWidgetText)
    }

    @Test
    fun exitedCompetitionHidesAfter24Hours() {
        val exitStr = "2026-09-16T20:58:00Z"
        val exitMs = MatchStateMachine.parseUtcIso(exitStr)!!
        val base = BarcelonaFeed(
            version = "2026-12-29", season = "2026–27", coach = "Mauricio Pochettino", streakText = "3W 5D 9L",
            leaguePos = 17, leaguePts = 14, leagueGap = "+1 vs 18th", leagueForm = listOf("L", "W", "L"),
            uclPos = 20, uclPts = 8, cup2ExitedAtUtc = exitStr,
            broadcastIndia = emptyMap(), availability = emptyList(), matches = emptyMap(),
            fixtures = emptyList(), leagueTable = emptyList(), uclTable = emptyList(),
            squad = emptyList(), leaders = emptyList(), yearStats = emptyList()
        )
        assertTrue(base.isCompVisibleInWidget(exitStr, exitMs + 23L * 3_600_000L))
        assertTrue(!base.isCompVisibleInWidget(exitStr, exitMs + 24L * 3_600_000L + 1000L))
        assertTrue(base.activeWidgetCups(exitMs + 25L * 3_600_000L).none { it.label == "EFL" })
    }

    @Test
    fun tier1BreakingWindowWorks() {
        val now = MatchStateMachine.parseUtcIso("2026-12-29T06:00:00Z")!!
        val freshT1 = com.manutd.tracker.data.NewsTickerItem(
            id = "n1", tag = "TRANSFER", headline = "Deal update", source = "Test",
            url = "https://example.com", journalist = "David Ornstein", tier = 1,
            publishedAtUtc = "2026-12-28T18:00:00Z"
        )
        val oldT1 = freshT1.copy(id = "n2", publishedAtUtc = "2026-12-25T00:00:00Z")
        val freshT2 = freshT1.copy(id = "n3", tier = 2)
        assertTrue(freshT1.isFreshBreaking(now))
        assertTrue(!oldT1.isFreshBreaking(now))
        assertTrue(!freshT2.isFreshBreaking(now))
        assertEquals("TIER 1 · ORNSTEIN", freshT1.badgeLabel)
    }

    @Test
    fun transferWindowTransitionsCleanly() {
        val ws = com.manutd.tracker.data.TransferWindowManager.DEFAULT_WINDOWS
        val openMs = ws[0].opensAtMillis
        val closeMs = ws[0].closesAtMillis

        val hidden = com.manutd.tracker.data.TransferWindowManager.resolve(ws, openMs - 150L * 3_600_000L)
        assertEquals(com.manutd.tracker.data.TransferWindowPhase.HIDDEN, hidden.phase)
        assertTrue(!hidden.showOnWidget)

        val soon = com.manutd.tracker.data.TransferWindowManager.resolve(ws, openMs - 65L * 3_600_000L)
        assertEquals(com.manutd.tracker.data.TransferWindowPhase.OPENS_SOON, soon.phase)
        assertTrue(soon.showOnWidget && !soon.isOpen)

        val open = com.manutd.tracker.data.TransferWindowManager.resolve(ws, openMs + 10L * 24L * 3_600_000L)
        assertEquals(com.manutd.tracker.data.TransferWindowPhase.OPEN, open.phase)
        assertTrue(open.isOpen)

        val ending = com.manutd.tracker.data.TransferWindowManager.resolve(ws, closeMs - 99L * 3_600_000L)
        assertEquals(com.manutd.tracker.data.TransferWindowPhase.ENDING_SOON, ending.phase)
        assertTrue(ending.isOpen && ending.showOnWidget)

        val after = com.manutd.tracker.data.TransferWindowManager.resolve(ws, closeMs + 2L * 3_600_000L)
        assertEquals(com.manutd.tracker.data.TransferWindowPhase.HIDDEN, after.phase)
        assertEquals("Summer 2027", after.window.name)
    }

    @Test
    fun liveClockAndStoppageTimeTrackedAccurately() {
        val htFixtures = listOf(
            sampleFixtures()[0].copy(status = "HT", hs = 1, `as` = 0, liveClock = "45'+3'"),
            sampleFixtures()[1]
        )
        val htState = MatchStateMachine.resolveWidgetState(htFixtures, sunKo + 50L * 60_000L)!!
        assertEquals(WidgetMode.LIVE, htState.mode)
        assertEquals("● HT · 45'+3'", htState.statusText)
        assertEquals(45, htState.liveMinute)

        val stoppageFixtures = listOf(
            sampleFixtures()[0].copy(status = "1H", hs = 1, `as` = 0, liveClock = "45'+11'"),
            sampleFixtures()[1]
        )
        val stopState = MatchStateMachine.resolveWidgetState(stoppageFixtures, sunKo + 56L * 60_000L)!!
        assertEquals("● LIVE 45'+11'", stopState.statusText)

        val h2Fixtures = listOf(
            sampleFixtures()[0].copy(status = "2H", hs = 1, `as` = 0, liveClock = "46'"),
            sampleFixtures()[1]
        )
        val h2State = MatchStateMachine.resolveWidgetState(h2Fixtures, sunKo + 62L * 60_000L)!!
        assertEquals("● LIVE 46'", h2State.statusText)
        assertEquals(46, h2State.liveMinute)

        val offlineState = MatchStateMachine.resolveWidgetState(sampleFixtures(), sunKo + 58L * 60_000L)!!
        assertEquals(WidgetMode.LIVE, offlineState.mode)
        assertEquals("● LIVE · SYNC", offlineState.statusText)
        assertEquals(null, offlineState.liveMinute)

        val waitFt = MatchStateMachine.resolveWidgetState(sampleFixtures(), sunKo + 125L * 60_000L)!!
        assertEquals("● AWAITING FT", waitFt.statusText)

        assertNotNull(com.manutd.tracker.data.LiveMatchClient.parseEspnUtc("2026-12-30T19:30Z"))
        assertEquals("HT", com.manutd.tracker.data.LiveMatchClient.mapEspnStatus("STATUS_HALFTIME", 1, false))
        assertEquals("2H", com.manutd.tracker.data.LiveMatchClient.mapEspnStatus("STATUS_SECOND_HALF", 2, false))
        assertEquals("FT", com.manutd.tracker.data.LiveMatchClient.mapEspnStatus("STATUS_FULL_TIME", 2, true))
    }

    @Test
    fun autoSelectActiveMatchWorks() {
        val fixtures = listOf(
            sampleFixtures()[0].copy(status = "FT", hs = 2, `as` = 0, finishedAtMillis = sunKo + 110L * 60_000L),
            sampleFixtures()[1].copy(status = "2H", hs = 1, `as` = 1, liveClock = "52'")
        )
        val picked = MatchStateMachine.resolveActiveMatchId(
            fixtures, sunKo + 180L * 60_000L, setOf("mun-sun", "bha-mun"), "mun-sun"
        )
        assertEquals("bha-mun", picked)
    }

    @Test
    fun liveStandingsAndFormUpdateCleanly() {
        val baseFeed = BarcelonaFeed(
            version = "2026-12-28", season = "2026–27", coach = "Mauricio Pochettino", streakText = "3W 5D 9L",
            leaguePos = 17, leaguePts = 14, leagueGap = "+1 vs 18th", leagueForm = listOf("L", "W", "L", "L", "W"),
            uclPos = 20, uclPts = 8,
            broadcastIndia = emptyMap(), availability = emptyList(), matches = emptyMap(),
            fixtures = listOf(
                sampleFixtures()[0].copy(id = "f1", kickoffMillis = sunKo - 20L * 86_400_000L, status = "FT", res = "L"),
                sampleFixtures()[0].copy(id = "f2", kickoffMillis = sunKo - 16L * 86_400_000L, status = "FT", res = "W"),
                sampleFixtures()[0].copy(id = "f3", kickoffMillis = sunKo - 12L * 86_400_000L, status = "FT", res = "L"),
                sampleFixtures()[0].copy(id = "f4", kickoffMillis = sunKo - 8L * 86_400_000L, status = "FT", res = "L"),
                sampleFixtures()[0].copy(id = "f5", kickoffMillis = sunKo - 3L * 86_400_000L, status = "FT", res = "W"),
                sampleFixtures()[0].copy(id = "mun-sun", kickoffMillis = sunKo, status = "FT", hs = 2, `as` = 0, res = "W")
            ),
            leagueTable = emptyList(), uclTable = emptyList(),
            squad = emptyList(), leaders = emptyList(), yearStats = emptyList()
        )
        val table = (1..18).map { rank ->
            when (rank) {
                15 -> com.manutd.tracker.data.StandingRow(15, "Manchester United", 18, 4, 5, 9, 25, 35, "-10", 17, emptyList(), null, null)
                18 -> com.manutd.tracker.data.StandingRow(18, "Fulham", 18, 2, 7, 9, 16, 29, "-13", 13, emptyList(), "rel", "Relegation")
                else -> com.manutd.tracker.data.StandingRow(rank, "Team $rank", 18, 6, 4, 8, 20, 20, "0", 22, emptyList(), null, null)
            }
        }
        val overlay = com.manutd.tracker.data.LiveStandingsOverlay(
            leagueTable = table, leaguePos = 15, leaguePts = 17,
            leagueGap = com.manutd.tracker.data.LiveMatchClient.computeGapText(15, 17, table),
            streakText = "4W 5D 9L", uclTable = emptyList(), uclPos = null, uclPts = null,
            fetchedAtMillis = sunKo + 7200_000L
        )
        val updated = com.manutd.tracker.data.LiveMatchClient.applyStandings(baseFeed, overlay)
        assertEquals(15, updated.leaguePos)
        assertEquals(17, updated.leaguePts)
        assertEquals("+4 vs 18th", updated.leagueGap)
        assertEquals("4W 5D 9L", updated.streakText)
        assertEquals(listOf("W", "L", "L", "W", "W"), updated.leagueForm)
        assertEquals(listOf("W", "L", "L", "W", "W"), updated.leagueTable.first { it.pos == 15 }.form)
    }

    @Test
    fun finishedAtClampingAndShootoutAndScheduleWork() {
        val ko = sunKo
        // Fetched 6 hours late (e.g. after updating the app) -> clamped to ko + 120m (NOT ko + 6h!)
        val lateFt = com.manutd.tracker.data.LiveMatchClient.estimateFinishedAt("FT", ko, ko + 6L * 3_600_000L, null)
        assertEquals(ko + 120L * 60_000L, lateFt)

        // Bogus cached finishedAt from v1.5.1 (ko + 5h) -> clamped cleanly so widget flips immediately to Brighton!
        val clamped = com.manutd.tracker.data.LiveMatchClient.estimateFinishedAt("FT", ko, ko + 27L * 3_600_000L, ko + 5L * 3_600_000L)
        assertEquals(ko + 120L * 60_000L, clamped)

        // After 24h from clamped real FT -> widget rolls over cleanly to Brighton!
        val rolled = MatchStateMachine.resolveWidgetState(
            listOf(sampleFixtures()[0].copy(status = "FT", hs = 2, `as` = 0, finishedAtMillis = clamped), sampleFixtures()[1]),
            ko + 26L * 3_600_000L + 60_000L
        )!!
        assertEquals(WidgetMode.COUNTDOWN, rolled.mode)
        assertEquals("bha-mun", rolled.fixture.id)

        // Penalty shootout winner is WIN (not DRAW!) and formats scoreText cleanly
        val penWin = sampleFixtures()[0].copy(status = "PEN_FT", hs = 1, `as` = 1, penH = 5, penA = 4)
        assertEquals("WIN", penWin.clubOutcome)
        assertEquals("1 – 1 (5–4 pen)", penWin.scoreText)

        // Schedule sync updates rescheduled Brighton kickoff
        val movedKo = MatchStateMachine.parseUtcIso("2027-01-02T12:30:00Z")!!
        val reschedFeed = com.manutd.tracker.data.LiveMatchClient.applySchedule(
            BarcelonaFeed(
                version = "2026-12-28", season = "2026–27", coach = "Mauricio Pochettino", streakText = "4W 5D 9L",
                leaguePos = 15, leaguePts = 17, leagueGap = "+4 vs 18th", leagueForm = listOf("W", "L", "L", "W", "W"),
                uclPos = 20, uclPts = 8, broadcastIndia = emptyMap(), availability = emptyList(), matches = emptyMap(),
                fixtures = sampleFixtures(), leagueTable = emptyList(), uclTable = emptyList(),
                squad = emptyList(), leaders = emptyList(), yearStats = emptyList()
            ),
            listOf(sampleFixtures()[1].copy(id = "espn-401878728", kickoffMillis = movedKo, timeIST = "6:00 PM IST"))
        )
        assertEquals(movedKo, reschedFeed.fixtures.first { it.id == "bha-mun" }.kickoffMillis)
        assertEquals("6:00 PM IST", reschedFeed.fixtures.first { it.id == "bha-mun" }.timeIST)
    }

    @Test
    fun rolloverNeverFallsBackToSunderlandAndTeamIdsMatchExactly() {
        val rawFixtures = listOf(
            sampleFixtures()[0].copy(
                status = "FT", hs = 2, `as` = 0, res = "W",
                finishedAtMillis = sunKo + 120L * 60_000L, detailId = "mun-sun"
            ),
            sampleFixtures()[1].copy(
                status = "NS", kickoffMillis = MatchStateMachine.parseUtcIso("2027-01-02T12:30:00Z")!!,
                timeIST = "6:00 PM IST", detailId = null
            )
        )
        val sunOnlyFeed = BarcelonaFeed(
            version = "2026-12-28", season = "2026–27", coach = "Mauricio Pochettino", streakText = "4W 5D 9L",
            leaguePos = 15, leaguePts = 17, leagueGap = "+4 vs 18th", leagueForm = listOf("W", "L", "L", "W", "W"),
            uclPos = 20, uclPts = 8, broadcastIndia = emptyMap(), availability = emptyList(),
            matches = emptyMap(), fixtures = rawFixtures, leagueTable = emptyList(), uclTable = emptyList(),
            squad = emptyList(), leaders = emptyList(), yearStats = emptyList()
        )
        val ensured = com.manutd.tracker.data.LiveMatchClient.ensureMatchDetails(sunOnlyFeed)
        val after24h = MatchStateMachine.parseUtcIso("2027-01-01T00:46:00Z")!!
        val picked = MatchStateMachine.resolveActiveMatchId(
            ensured.fixtures, after24h, ensured.matches.keys, "mun-sun"
        )
        assertEquals("bha-mun", picked)
        assertEquals("bha-mun", ensured.fixtures.first { it.id == "bha-mun" }.detailId)
        assertEquals("6:00 PM IST", ensured.matches["bha-mun"]!!.timeIST)

        // Exact ESPN team ID matching prevents Manchester City goals from being tagged as Manchester United ("home")
        val derbyJson = """
            {
              "header": {
                "competitions": [{
                  "date": "2027-01-10T16:30Z",
                  "status": {"period": 2, "displayClock": "70'", "type": {"name": "STATUS_SECOND_HALF", "completed": false, "shortDetail": "70'"}},
                  "competitors": [
                    {"homeAway": "home", "score": "1", "team": {"id": "360", "displayName": "Manchester United"}},
                    {"homeAway": "away", "score": "1", "team": {"id": "382", "displayName": "Manchester City"}}
                  ]
                }]
              },
              "keyEvents": [
                {
                  "type": {"type": "goal"},
                  "clock": {"displayValue": "55'"},
                  "team": {"id": "382", "displayName": "Manchester City"},
                  "participants": [{"athlete": {"displayName": "Erling Haaland"}}]
                },
                {
                  "type": {"type": "substitution"},
                  "clock": {"displayValue": "65'"},
                  "team": {"id": "360", "displayName": "Manchester United"},
                  "participants": [
                    {"athlete": {"displayName": "Mason Mount"}},
                    {"athlete": {"displayName": "Bruno Fernandes"}}
                  ]
                }
              ]
            }
        """.trimIndent()
        val parsed = com.manutd.tracker.data.LiveMatchClient.parseSummaryJson(
            "999", "eng.1", "Premier League", derbyJson, MatchStateMachine.parseUtcIso("2027-01-10T17:45:00Z")!!
        )!!
        assertEquals("away", parsed.events[0].team)
        assertEquals("home", parsed.events[1].team)
        assertEquals("Mason Mount IN", parsed.events[1].player)
        assertEquals("Bruno Fernandes OUT", parsed.events[1].detail)
    }
}
