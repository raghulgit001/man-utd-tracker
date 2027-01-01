package com.manutd.tracker.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.manutd.tracker.data.BarcelonaFeed
import com.manutd.tracker.data.CrestResolver
import com.manutd.tracker.data.LineupPlayer
import com.manutd.tracker.data.MatchDetail
import com.manutd.tracker.data.MatchStateMachine
import com.manutd.tracker.data.WidgetPrefs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    feed: BarcelonaFeed,
    nowMillis: Long,
    selectedMatchId: String,
    spoilersHidden: Boolean,
    onSelectMatch: (String) -> Unit,
    onOpenFixtures: () -> Unit
) {
    val context = LocalContext.current
    var subTab by remember { mutableIntStateOf(0) } // 0 Overview, 1 Lineups, 2 Commentary, 3 Stats & xG, 4 H2H
    var pitchSideHome by remember { mutableStateOf(true) }
    var commFilter by remember { mutableStateOf("all") }
    var revealedIds by remember { mutableStateOf(setOf<String>()) }
    var selectedPlayer by remember { mutableStateOf<Pair<String, LineupPlayer>?>(null) }
    var pollPick by remember(selectedMatchId) { mutableStateOf(WidgetPrefs.getPollPick(context, selectedMatchId)) }

    val match = feed.matches[selectedMatchId] ?: feed.matches.values.first()
    val spoiled = spoilersHidden && match.status.uppercase() in MatchStateMachine.FINISHED_CODES && match.id !in revealedIds
    val nextFixture = feed.fixtures.firstOrNull { it.status == "NS" }
    val broadcast = feed.broadcastIndia[match.comp] ?: "Check India broadcaster"

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { Spacer(Modifier.height(2.dp)) }

        // Availability & Rotation Watch Strip
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                feed.availability.forEach { a ->
                    val badgeColor = when (a.status.uppercase()) {
                        "OUT", "SUSPENDED" -> UtdColors.LossRed
                        "DOUBT", "DOUBTFUL" -> UtdColors.DrawGray
                        else -> UtdColors.WinGreen
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = UtdColors.Card,
                        border = BorderStroke(1.dp, UtdColors.Border)
                    ) {
                        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(a.name, color = UtdColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                Text(
                                    a.status,
                                    color = badgeColor,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                            Text(a.note, color = UtdColors.TextMuted, fontSize = 11.sp, maxLines = 1)
                        }
                    }
                }
            }
        }

        // Quick Match Switcher (Man Utd fixtures only)
        item {
            val activeWidgetState = remember(feed.fixtures, nowMillis) {
                MatchStateMachine.resolveWidgetState(feed.fixtures, nowMillis)
            }
            val activeFixtureId = activeWidgetState?.fixture?.id
            val baseSwitcher = listOfNotNull(
                activeFixtureId,
                nextFixture?.id,
                "mun-sun",
                "mun-nfo",
                "ars-mun",
                "mun-rbl"
            ).distinct().filter { feed.matches.containsKey(it) }.map { id ->
                val dm = feed.matches[id]!!
                val st = dm.status.uppercase()
                val oppShort = CrestResolver.compactName(
                    if (dm.home.contains("Manchester United", true)) dm.away else dm.home
                )
                val label = when {
                    st in MatchStateMachine.LIVE_CODES -> "● ${dm.liveClock ?: st} · ${CrestResolver.compactName(dm.home)} ${dm.scoreH ?: 0}–${dm.scoreA ?: 0} ${CrestResolver.compactName(dm.away)}"
                    st in MatchStateMachine.FINISHED_CODES && dm.scoreH != null && dm.scoreA != null -> "${CrestResolver.compactName(dm.home)} ${dm.scoreH}–${dm.scoreA} ${CrestResolver.compactName(dm.away)}"
                    id == activeFixtureId || id == nextFixture?.id -> "NEXT · $oppShort"
                    else -> "${CrestResolver.compactName(dm.home)} vs ${CrestResolver.compactName(dm.away)}"
                }
                id to label
            }.toMutableList()
            if (baseSwitcher.none { it.first == selectedMatchId }) {
                val activeLabel = if (match.status in MatchStateMachine.LIVE_CODES) {
                    "● LIVE · ${CrestResolver.compactName(match.home)} ${match.scoreH ?: 0}–${match.scoreA ?: 0} ${CrestResolver.compactName(match.away)}"
                } else {
                    "${CrestResolver.compactName(match.home)} vs ${CrestResolver.compactName(match.away)}"
                }
                baseSwitcher.add(0, selectedMatchId to activeLabel)
            }
            val switcher = baseSwitcher.toList()

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                switcher.forEach { (id, label) ->
                    val active = id == selectedMatchId
                    val isChipLive = feed.matches[id]?.status?.uppercase() in MatchStateMachine.LIVE_CODES
                    FilterChip(
                        selected = active,
                        onClick = { onSelectMatch(id) },
                        label = {
                            Text(
                                if (spoilersHidden && !isChipLive && feed.matches[id]?.status?.uppercase() in MatchStateMachine.FINISHED_CODES && id !in revealedIds) label.replace(Regex("\\d–\\d"), "?–?") else label,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = if (isChipLive) Color(0xFFB91C1C) else UtdColors.BlueBright,
                            selectedLabelColor = Color.White,
                            containerColor = UtdColors.Card,
                            labelColor = if (isChipLive) Color(0xFFFCA5A5) else UtdColors.TextMuted
                        )
                    )
                }
            }
        }

        // Scoreboard Hero Glass Card
        item {
            val statusUpper = match.status.uppercase()
            val isSkipped = statusUpper in MatchStateMachine.SKIP_CODES
            val isFinished = statusUpper in MatchStateMachine.FINISHED_CODES
            val isExplicitLive = statusUpper in MatchStateMachine.LIVE_CODES
            val koMsForMatch = remember(match.id, feed.fixtures) {
                feed.fixtures.firstOrNull { it.id == match.id || it.detailId == match.id }?.kickoffMillis
                    ?: match.kickoffMillis.takeIf { it > 0L }
                    ?: nextFixture?.kickoffMillis
                    ?: nowMillis
            }
            val isPreMatchFuture = !isSkipped && (statusUpper == "NS" || statusUpper == "UPCOMING") && nowMillis < koMsForMatch
            val isPastKickoffUnsynced = !isSkipped && (statusUpper == "NS" || statusUpper == "UPCOMING") && nowMillis >= koMsForMatch
            val showLiveScore = isExplicitLive
            val clkLabel = match.liveClock?.takeIf { it.isNotBlank() }

            val pillText = when {
                statusUpper == "POSTP" -> "POSTPONED"
                statusUpper == "CANC" || statusUpper == "ABD" -> "CANCELLED"
                isFinished -> when (statusUpper) {
                    "AET" -> "FULL TIME (AET)"
                    "PEN_FT" -> "FULL TIME (PEN)"
                    else -> "FULL TIME"
                }
                statusUpper == "HT" -> if (clkLabel != null) "● HALFTIME · $clkLabel" else "● HALFTIME"
                statusUpper == "1H" -> if (clkLabel != null) "● 1ST HALF · $clkLabel" else "● 1ST HALF"
                statusUpper == "2H" -> if (clkLabel != null) "● 2ND HALF · $clkLabel" else "● 2ND HALF"
                statusUpper == "ET" -> if (clkLabel != null) "● EXTRA TIME · $clkLabel" else "● EXTRA TIME"
                statusUpper == "PEN" -> "● PENALTIES"
                isExplicitLive -> if (clkLabel != null) "● LIVE · $clkLabel" else "● LIVE"
                isPastKickoffUnsynced -> "● LIVE · SYNCING"
                else -> "UPCOMING"
            }

            val matchOutcomeColor = if (isFinished && match.scoreH != null && match.scoreA != null) {
                val isHome = match.home.contains("Manchester United", ignoreCase = true)
                val our = if (isHome) match.scoreH else match.scoreA
                val opp = if (isHome) match.scoreA else match.scoreH
                if (our == opp && statusUpper == "PEN_FT" && match.penH != null && match.penA != null) {
                    val ourPen = if (isHome) match.penH else match.penA
                    val oppPen = if (isHome) match.penA else match.penH
                    if (ourPen > oppPen) Color(0xFF4ADE80) else if (ourPen < oppPen) Color(0xFFF87171) else Color(0xFFCBD5E1)
                } else {
                    when {
                        our > opp -> Color(0xFF4ADE80)
                        our == opp -> Color(0xFFCBD5E1)
                        else -> Color(0xFFF87171)
                    }
                }
            } else UtdColors.Gold

            val pillColor = when {
                isSkipped -> Color(0xFFFCD34D)
                isFinished -> if (spoiled) UtdColors.Gold else matchOutcomeColor
                isExplicitLive || isPastKickoffUnsynced -> Color(0xFFFCA5A5)
                else -> UtdColors.Gold
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF3B0D14), Color(0xFF1D1117), Color(0xFF140D11))
                        )
                    )
                    .border(1.dp, if (isExplicitLive) Color(0x88EF4444) else Color(0x38FFFFFF), RoundedCornerShape(22.dp))
                    .padding(16.dp)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "${match.comp.uppercase()} · ${match.round}",
                            color = UtdColors.TextMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (isExplicitLive || isPastKickoffUnsynced) Color(0x44EF4444) else Color(0x28FFFFFF)
                        ) {
                            Text(
                                pillText,
                                color = pillColor,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        TeamCrestBlock(match.home, Modifier.weight(1f))

                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 6.dp)) {
                            if (isPreMatchFuture) {
                                Text(
                                    "KICKOFF IN",
                                    color = UtdColors.TextMuted,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.sp
                                )
                                Text(
                                    MatchStateMachine.formatCountdownWithSeconds(koMsForMatch - nowMillis),
                                    color = Color.White,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Black,
                                    fontFamily = FontFamily.Monospace
                                )
                                Text(
                                    "${match.dateIST} · ${match.timeIST}",
                                    color = UtdColors.Gold,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            } else if (isSkipped) {
                                Text(
                                    if (statusUpper == "POSTP") "POSTP" else "CANC",
                                    color = Color(0xFFFCD34D),
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Black,
                                    fontFamily = FontFamily.Monospace
                                )
                                Text(
                                    "New time syncs automatically",
                                    color = UtdColors.TextMuted,
                                    fontSize = 10.5.sp
                                )
                            } else if (isPastKickoffUnsynced) {
                                Text(
                                    "LIVE",
                                    color = Color(0xFFFCA5A5),
                                    fontSize = 26.sp,
                                    fontWeight = FontWeight.Black,
                                    fontFamily = FontFamily.Monospace
                                )
                                Text(
                                    "Fetching live feed…",
                                    color = UtdColors.TextMuted,
                                    fontSize = 11.sp
                                )
                            } else if (spoiled) {
                                Text("? – ?", color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Black)
                                Spacer(Modifier.height(4.dp))
                                Button(
                                    onClick = { revealedIds = revealedIds + match.id },
                                    colors = ButtonDefaults.buttonColors(containerColor = UtdColors.BlueBright),
                                    shape = RoundedCornerShape(50)
                                ) {
                                    Text("Reveal Score", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            } else {
                                Text(
                                    "${match.scoreH ?: 0} – ${match.scoreA ?: 0}",
                                    color = Color.White,
                                    fontSize = 34.sp,
                                    fontWeight = FontWeight.Black,
                                    fontFamily = FontFamily.Monospace
                                )
                                if (match.penH != null && match.penA != null) {
                                    Text(
                                        "(${match.penH}–${match.penA} pen)",
                                        color = UtdColors.Gold,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                                when {
                                    showLiveScore -> {
                                        val syncedAgo = match.lastLiveSyncMillis?.let {
                                            val secs = ((nowMillis - it) / 1000L).coerceAtLeast(0L)
                                            if (secs < 60L) "Updated ${secs}s ago" else "Updated ${secs / 60L}m ago"
                                        } ?: "Live via ESPN"
                                        Text(
                                            listOfNotNull(match.ht?.let { "HT $it" }, syncedAgo).joinToString(" · "),
                                            color = Color(0xFFFCA5A5),
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    match.ht != null -> {
                                        Text("HT ${match.ht} · ${match.timeIST}", color = UtdColors.TextMuted, fontSize = 11.sp)
                                    }
                                }
                            }
                        }

                        TeamCrestBlock(match.away, Modifier.weight(1f))
                    }

                    // Chronological goalscorers & red cards (Home left, Away right; no yellows)
                    val heroEvents = remember(match.id, match.events) {
                        match.events
                            .filter { it.type == "goal" || it.type == "red" }
                            .sortedBy { it.min }
                    }
                    if ((isFinished || isExplicitLive) && !spoiled && heroEvents.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(Color(0x26FFFFFF))
                        )
                        Spacer(Modifier.height(8.dp))
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            heroEvents.forEach { e ->
                                val isHomeEv = e.team.equals("home", ignoreCase = true)
                                val icon = if (e.type == "red") "🟥" else "⚽"
                                val cleanName = e.player.replace(" (C)", "").trim()
                                val evClk = e.clockLabel ?: "${e.min}'"
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier.weight(1f),
                                        contentAlignment = Alignment.CenterEnd
                                    ) {
                                        if (isHomeEv) {
                                            Text(
                                                text = "$icon $cleanName $evClk",
                                                color = if (e.type == "red") Color(0xFFFCA5A5) else Color(0xFFF1F5F9),
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                textAlign = TextAlign.End,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(end = 8.dp)
                                            )
                                        }
                                    }
                                    Box(
                                        modifier = Modifier
                                            .width(1.dp)
                                            .height(14.dp)
                                            .background(Color(0x30FFFFFF))
                                    )
                                    Box(
                                        modifier = Modifier.weight(1f),
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        if (!isHomeEv) {
                                            Text(
                                                text = "$evClk $cleanName $icon",
                                                color = if (e.type == "red") Color(0xFFFCA5A5) else Color(0xFFF1F5F9),
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                textAlign = TextAlign.Start,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(start = 8.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Text(
                        "${match.venue}  ·  📺 $broadcast",
                        color = UtdColors.TextMuted,
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 2
                    )

                    if (isPreMatchFuture) {
                        Spacer(Modifier.height(12.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("H" to match.home, "D" to "Draw", "A" to match.away).forEach { (k, label) ->
                                val picked = pollPick == k
                                val pct = when (k) { "H" -> "14%"; "D" -> "18%"; else -> "68%" }
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable {
                                            pollPick = k
                                            WidgetPrefs.setPollPick(context, match.id, k)
                                        },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (picked) UtdColors.BlueBright else Color(0x1EFFFFFF),
                                    border = BorderStroke(1.dp, if (picked) Color.White.copy(alpha = 0.4f) else UtdColors.Border)
                                ) {
                                    Column(
                                        Modifier.padding(vertical = 7.dp, horizontal = 4.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(label, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (pollPick != null) Text(pct, color = Color.White.copy(alpha = 0.85f), fontSize = 10.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Match Center Sub-Tabs
        item {
            val labels = listOf("Overview", "Lineups", "Commentary", "Stats & xG", "H2H")
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                labels.forEachIndexed { idx, label ->
                    FilterChip(
                        selected = subTab == idx,
                        onClick = { subTab = idx },
                        label = { Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Color.White,
                            selectedLabelColor = Color(0xFF0F172A),
                            containerColor = UtdColors.Card,
                            labelColor = UtdColors.TextMuted
                        )
                    )
                }
            }
        }

        if (spoiled) {
            item {
                CardBox {
                    Text("🙈 Morning Spoiler-Free Mode", fontWeight = FontWeight.Bold, color = UtdColors.TextPrimary)
                    Spacer(Modifier.height(4.dp))
                    Text("Tap \"Reveal Score\" above to view momentum, lineups, commentary, and stats.", color = UtdColors.TextMuted, fontSize = 12.sp)
                }
            }
        } else {
            when (subTab) {
                0 -> item { OverviewSection(match, onOpenFixtures) }
                1 -> item {
                    LineupsSection(
                        match = match,
                        homeSelected = pitchSideHome,
                        onToggleSide = { pitchSideHome = it },
                        onPlayerClick = { team, p -> selectedPlayer = team to p }
                    )
                }
                2 -> item { CommentarySection(match, commFilter) { commFilter = it } }
                3 -> item { StatsAndShotMapSection(match) }
                4 -> item { H2HSection(match) }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }

    selectedPlayer?.let { (team, player) ->
        ModalBottomSheet(
            onDismissRequest = { selectedPlayer = null },
            containerColor = UtdColors.Card
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (team.contains("Manchester United")) UtdColors.Blue else Color(0xFF334155)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("${player.num}", color = Color.White, fontWeight = FontWeight.Black, fontSize = 18.sp)
                        }
                        Column {
                            Text(player.name, color = UtdColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                            Text("$team · ${player.pos}", color = UtdColors.TextMuted, fontSize = 12.sp)
                        }
                    }
                    player.rating?.let {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(UtdColors.ratingColor(it))
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(String.format("%.1f", it), color = Color.White, fontWeight = FontWeight.Black, fontSize = 15.sp)
                        }
                    }
                }
                if (player.stats.isNotEmpty()) {
                    player.stats.entries.chunked(2).forEach { pair ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { (k, v) ->
                                Surface(
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp),
                                    color = UtdColors.Bg
                                ) {
                                    Column(Modifier.padding(10.dp)) {
                                        Text(k, color = UtdColors.TextMuted, fontSize = 11.sp)
                                        Text(v, color = UtdColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Text("Detailed match stats update after kickoff.", color = UtdColors.TextMuted, fontSize = 12.sp)
                }
                Spacer(Modifier.height(22.dp))
            }
        }
    }
}

@Composable
private fun TeamCrestBlock(name: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(Color(0x28FFFFFF))
                .border(1.dp, Color(0x55FFFFFF), CircleShape)
                .padding(8.dp),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(CrestResolver.resForTeam(name)),
                contentDescription = name,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            CrestResolver.shortName(name),
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.Black,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun OverviewSection(match: MatchDetail, onOpenFixtures: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        CardBox {
            Text("Match Report", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = UtdColors.TextPrimary)
            Spacer(Modifier.height(4.dp))
            Text(match.summary, color = UtdColors.TextMuted, fontSize = 12.5.sp, lineHeight = 18.sp)
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Kit: ${match.kit}", color = UtdColors.Gold, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Text("All Fixtures →", color = UtdColors.BlueBright, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { onOpenFixtures() })
            }
        }

        CardBox {
            Text("Match Info & Coaches", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = UtdColors.TextPrimary)
            Spacer(Modifier.height(8.dp))
            MatchInfoRow("Home Coach", match.homeCoach.ifBlank { "TBC" })
            MatchInfoRow("Away Coach", match.awayCoach.ifBlank { "TBC" })
            MatchInfoRow("Venue", match.venue)
            MatchInfoRow("Attendance", match.attendance.ifBlank { "TBC" })
            MatchInfoRow("Referee", match.referee.ifBlank { "TBC" })
            match.ht?.let { MatchInfoRow("Half-Time", it) }
            val localSuffix = if (match.localTime.isNotBlank() && !match.localTime.equals("IST", ignoreCase = true)) " (${match.localTime})" else ""
            MatchInfoRow("Kickoff", "${match.dateIST} · ${match.timeIST}$localSuffix")
            MatchInfoRow("Kit", match.kit)
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Text("All Fixtures →", color = UtdColors.BlueBright, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { onOpenFixtures() })
            }
        }

        if (match.momentum.isNotEmpty()) {
            CardBox {
                Text("Attack Momentum", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = UtdColors.TextPrimary)
                Spacer(Modifier.height(8.dp))
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(92.dp)
                ) {
                    val midY = size.height / 2f
                    drawLine(Color(0x33FFFFFF), Offset(0f, midY), Offset(size.width, midY), strokeWidth = 1.5f)
                    val bw = size.width / match.momentum.size
                    match.momentum.forEachIndexed { idx, v ->
                        val frac = (kotlin.math.abs(v) / 100f).coerceIn(0.05f, 1f)
                        val h = frac * (midY - 6f)
                        val isHome = v >= 0
                        drawRect(
                            color = if (isHome) UtdColors.BlueBright else UtdColors.GarnetBright,
                            topLeft = Offset(idx * bw + 0.5f, if (isHome) midY - h else midY),
                            size = Size((bw - 1f).coerceAtLeast(1f), h)
                        )
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("0'", color = UtdColors.TextMuted, fontSize = 10.sp)
                    Text("HT", color = UtdColors.TextMuted, fontSize = 10.sp)
                    Text("90'+", color = UtdColors.TextMuted, fontSize = 10.sp)
                }
            }
        }

        match.potm?.let { p ->
            CardBox {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text("PLAYER OF THE MATCH", color = UtdColors.TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Text("#${p.num} ${p.name}", color = UtdColors.TextPrimary, fontWeight = FontWeight.Black, fontSize = 16.sp)
                        Text(p.note, color = UtdColors.TextMuted, fontSize = 12.sp)
                    }
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(UtdColors.ratingColor(p.rating)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(String.format("%.1f", p.rating), color = Color.White, fontWeight = FontWeight.Black, fontSize = 16.sp)
                    }
                }
            }
        }

        if (match.events.isNotEmpty()) {
            CardBox {
                Text("Match Timeline", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = UtdColors.TextPrimary)
                Spacer(Modifier.height(8.dp))
                match.events.forEach { e ->
                    val icon = when (e.type) { "goal" -> "⚽"; "red" -> "🟥"; "yellow" -> "🟨"; "sub" -> "🔁"; else -> "•" }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(50.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(UtdColors.CardElevated)
                                .padding(vertical = 2.dp, horizontal = 2.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(e.clockLabel ?: "${e.min}'", color = UtdColors.Gold, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, maxLines = 1)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("$icon ${e.player}", color = UtdColors.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            Text("${e.detail}${e.score?.let { " · $it" } ?: ""}", color = UtdColors.TextMuted, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MatchInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(label, color = UtdColors.TextMuted, fontSize = 11.5.sp, modifier = Modifier.width(96.dp))
        Text(
            value,
            color = UtdColors.TextPrimary,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun LineupsSection(
    match: MatchDetail,
    homeSelected: Boolean,
    onToggleSide: (Boolean) -> Unit,
    onPlayerClick: (String, LineupPlayer) -> Unit
) {
    val teamName = if (homeSelected) match.home else match.away
    val teamKey = if (homeSelected) "home" else "away"
    val players = if (homeSelected) match.homeXI else match.awayXI
    val formation = if (homeSelected) match.homeFormation else match.awayFormation
    val coach = if (homeSelected) match.homeCoach else match.awayCoach
    val subs = if (homeSelected) match.homeSubs else match.awaySubs
    val isUtd = teamName.contains("Manchester United", ignoreCase = true)

    val allSubEvents = remember(match.id, match.events) {
        match.events.filter { it.type == "sub" }.sortedBy { it.min }
    }
    val teamSubEvents = remember(allSubEvents, teamKey) {
        allSubEvents.filter { it.team.equals(teamKey, ignoreCase = true) }
    }
    val usedSubs = subs.filter { !it.inMin.isNullOrBlank() }
    val unusedSubs = subs.filter { it.inMin.isNullOrBlank() }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = homeSelected,
                onClick = { onToggleSide(true) },
                label = { Text("${CrestResolver.shortName(match.home)} (${match.homeFormation})", fontSize = 11.sp, maxLines = 1) },
                modifier = Modifier.weight(1f)
            )
            FilterChip(
                selected = !homeSelected,
                onClick = { onToggleSide(false) },
                label = { Text("${CrestResolver.shortName(match.away)} (${match.awayFormation})", fontSize = 11.sp, maxLines = 1) },
                modifier = Modifier.weight(1f)
            )
        }

        // Coach banner for selected team
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = UtdColors.Card,
            border = BorderStroke(1.dp, UtdColors.Border)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("HEAD COACH · $teamName", color = UtdColors.TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Text(coach.ifBlank { "To be confirmed" }, color = UtdColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                }
                Surface(shape = RoundedCornerShape(8.dp), color = UtdColors.CardElevated) {
                    Text(
                        formation,
                        color = UtdColors.Gold,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.82f)
                .clip(RoundedCornerShape(18.dp))
                .border(1.dp, UtdColors.Border, RoundedCornerShape(18.dp))
        ) {
            val wDp = maxWidth
            val hDp = maxHeight
            Canvas(Modifier.fillMaxSize()) {
                val stripes = 10
                val sh = size.height / stripes
                for (i in 0 until stripes) {
                    drawRect(if (i % 2 == 0) UtdColors.PitchLight else UtdColors.PitchDark, Offset(0f, i * sh), Size(size.width, sh))
                }
                val line = Color.White.copy(alpha = 0.35f)
                drawRect(line, Offset(16f, 16f), Size(size.width - 32f, size.height - 32f), style = Stroke(2.5f))
                drawLine(line, Offset(16f, size.height / 2f), Offset(size.width - 16f, size.height / 2f), 2f)
                drawCircle(line, size.width * 0.14f, Offset(size.width / 2f, size.height / 2f), style = Stroke(2f))
                drawRect(line, Offset(size.width * 0.22f, 16f), Size(size.width * 0.56f, size.height * 0.14f), style = Stroke(2f))
                drawRect(line, Offset(size.width * 0.22f, size.height * 0.86f - 16f), Size(size.width * 0.56f, size.height * 0.14f), style = Stroke(2f))
            }

            players.forEach { p ->
                val xPos = wDp * (p.x / 100f) - 34.dp
                val yPos = hDp * (p.y / 100f) - 24.dp
                Column(
                    modifier = Modifier
                        .offset(x = xPos, y = yPos)
                        .width(68.dp)
                        .clickable { onPlayerClick(teamName, p) },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(if (isUtd) UtdColors.Blue else Color(0xFF1E293B))
                                .border(2.dp, if (p.potm) UtdColors.Gold else if (isUtd) UtdColors.Garnet else Color.White, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("${p.num}", color = Color.White, fontWeight = FontWeight.Black, fontSize = 12.sp)
                        }
                        p.rating?.let {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .offset(x = 8.dp, y = 4.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(UtdColors.ratingColor(it))
                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                            ) {
                                Text(String.format("%.1f", it), color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        p.name,
                        color = Color.White,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0x99000000))
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }
            }
        }

        // Complete Opening Player List (Starting XI)
        CardBox {
            Text(
                "Opening Player List · $teamName (${players.size})",
                fontWeight = FontWeight.Bold,
                fontSize = 13.5.sp,
                color = UtdColors.TextPrimary
            )
            Text("Tap any player for full match stats", color = UtdColors.TextMuted, fontSize = 10.5.sp)
            Spacer(Modifier.height(8.dp))
            if (players.isEmpty()) {
                Text("Starting XI not published in this snapshot.", color = UtdColors.TextMuted, fontSize = 12.sp)
            } else {
                players.forEach { p ->
                    val subOutTag = p.tags.firstOrNull { it.contains("↓") }
                        ?: teamSubEvents.firstOrNull { ev ->
                            val cleanDetail = ev.detail.replace("OUT", "", ignoreCase = true).trim()
                            cleanDetail.isNotEmpty() && p.name.contains(cleanDetail.split(" ").last(), ignoreCase = true)
                        }?.let { "↓${it.min}'" }
                    val hasGoal = p.tags.any { it.contains("⚽") || it.contains("Goal", ignoreCase = true) } ||
                        match.events.any { it.type == "goal" && it.team.equals(teamKey, true) && it.player.contains(p.name.split(" ").last(), true) }
                    val hasRed = p.tags.any { it.contains("🟥") || it.contains("Red", ignoreCase = true) } ||
                        match.events.any { it.type == "red" && it.team.equals(teamKey, true) && it.player.contains(p.name.split(" ").last(), true) }
                    val isCaptain = p.tags.any { it.equals("C", ignoreCase = true) || it.equals("(C)", ignoreCase = true) }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onPlayerClick(teamName, p) }
                            .padding(vertical = 5.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .background(if (isUtd) UtdColors.Blue else Color(0xFF334155)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(if (p.num > 0) "${p.num}" else "–", color = Color.White, fontWeight = FontWeight.Black, fontSize = 11.sp)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(p.name, color = UtdColors.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (isCaptain) Text("(C)", color = UtdColors.Gold, fontSize = 10.sp, fontWeight = FontWeight.Black)
                                if (p.potm) Text("★", color = UtdColors.Gold, fontSize = 11.sp, fontWeight = FontWeight.Black)
                                if (hasGoal) Text("⚽", fontSize = 10.5.sp)
                                if (hasRed) Text("🟥", fontSize = 10.5.sp)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(p.pos, color = UtdColors.TextMuted, fontSize = 10.5.sp)
                                subOutTag?.let {
                                    Text(it, color = Color(0xFFFCA5A5), fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        p.rating?.let { r ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(UtdColors.ratingColor(r))
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            ) {
                                Text(String.format("%.1f", r), color = Color.White, fontWeight = FontWeight.Black, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }

        // Dedicated Substitutions Timeline Card (both teams, paired IN ← OUT)
        if (allSubEvents.isNotEmpty()) {
            CardBox {
                Text("Substitutions Timeline (${allSubEvents.size})", fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = UtdColors.TextPrimary)
                Spacer(Modifier.height(8.dp))
                allSubEvents.forEach { ev ->
                    val isHomeSub = ev.team.equals("home", ignoreCase = true)
                    val evTeamLabel = CrestResolver.shortName(if (isHomeSub) match.home else match.away)
                    val playerIn = ev.player.replace(" IN", "", ignoreCase = true).trim()
                    val playerOut = ev.detail.replace(" OUT", "", ignoreCase = true).trim()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(38.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(UtdColors.CardElevated)
                                .padding(vertical = 2.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("${ev.min}'", color = UtdColors.Gold, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                        }
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(5.dp),
                            color = if (isHomeSub) UtdColors.Blue.copy(alpha = 0.45f) else Color(0xFF334155)
                        ) {
                            Text(
                                evTeamLabel,
                                color = Color.White,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text("↑ $playerIn", color = Color(0xFF4ADE80), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (playerOut.isNotBlank()) {
                                Text("↓ $playerOut", color = Color(0xFFFCA5A5), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }

        // Complete Bench Card (Used & Unused Substitutes)
        CardBox {
            Text("$teamName Bench & Substitutes", fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = UtdColors.TextPrimary)
            Spacer(Modifier.height(6.dp))
            if (subs.isEmpty()) {
                Text("Bench list not published in this snapshot.", color = UtdColors.TextMuted, fontSize = 12.sp)
            } else {
                if (usedSubs.isNotEmpty()) {
                    Text("USED SUBSTITUTES", color = Color(0xFF4ADE80), fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(vertical = 3.dp))
                    usedSubs.forEach { s ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "${if (s.num > 0) "${s.num}  " else ""}${s.name} (${s.pos})",
                                    color = UtdColors.TextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (s.note.isNotBlank()) {
                                    Text(s.note, color = UtdColors.TextMuted, fontSize = 10.5.sp)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("↑${s.inMin}", color = Color(0xFF4ADE80), fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                                s.rating?.let { r ->
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(UtdColors.ratingColor(r))
                                            .padding(horizontal = 6.dp, vertical = 1.dp)
                                    ) {
                                        Text(String.format("%.1f", r), color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
                if (unusedSubs.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text("UNUSED BENCH", color = UtdColors.TextMuted, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(vertical = 3.dp))
                    unusedSubs.forEach { s ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "${if (s.num > 0) "${s.num}  " else ""}${s.name} (${s.pos})",
                                color = UtdColors.TextMuted,
                                fontSize = 11.5.sp,
                                modifier = Modifier.weight(1f)
                            )
                            Text(s.note.ifBlank { "Unused" }, color = UtdColors.TextMuted, fontSize = 10.5.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CommentarySection(match: MatchDetail, filter: String, onFilter: (String) -> Unit) {
    val chips = listOf("all" to "All", "key" to "Key", "goal" to "Goals", "card" to "Cards", "sub" to "Subs")
    val list = if (filter == "all") match.commentary else match.commentary.filter { it.cat == filter }
    CardBox {
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            chips.forEach { (k, label) ->
                FilterChip(selected = filter == k, onClick = { onFilter(k) }, label = { Text(label, fontSize = 11.sp) })
            }
        }
        Spacer(Modifier.height(8.dp))
        list.forEach { c ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    c.clockLabel ?: if (c.min < 0) "PRE" else "${c.min}'",
                    color = UtdColors.BlueBright,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    maxLines = 1,
                    modifier = Modifier.width(48.dp)
                )
                Text(c.text, color = UtdColors.TextPrimary, fontSize = 12.5.sp, lineHeight = 17.sp)
            }
        }
    }
}

@Composable
private fun StatsAndShotMapSection(match: MatchDetail) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (match.shots.isNotEmpty()) {
            CardBox {
                Text("Man Utd Shot Map (xG)", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = UtdColors.TextPrimary)
                Text("Green = Goal · Amber = Saved · Grey = Blocked/Off", color = UtdColors.TextMuted, fontSize = 11.sp)
                Spacer(Modifier.height(8.dp))
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                        .clip(RoundedCornerShape(12.dp))
                ) {
                    drawRect(UtdColors.PitchDark)
                    val line = Color.White.copy(alpha = 0.4f)
                    drawRect(line, Offset(12f, 12f), Size(size.width - 24f, size.height - 24f), style = Stroke(2f))
                    // Penalty box on right side
                    drawRect(line, Offset(size.width * 0.62f, size.height * 0.16f), Size(size.width * 0.38f - 12f, size.height * 0.68f), style = Stroke(2f))
                    drawRect(line, Offset(size.width * 0.84f, size.height * 0.32f), Size(size.width * 0.16f - 12f, size.height * 0.36f), style = Stroke(2f))
                    match.shots.forEach { s ->
                        val col = when (s.outcome) {
                            "GOAL" -> Color(0xFF22C55E)
                            "SAVED" -> Color(0xFFF59E0B)
                            else -> Color(0xFF94A3B8)
                        }
                        val rad = (7f + s.xg * 22f)
                        drawCircle(col.copy(alpha = 0.88f), rad, Offset(s.x * size.width, s.y * size.height))
                        drawCircle(Color.White.copy(alpha = 0.7f), rad, Offset(s.x * size.width, s.y * size.height), style = Stroke(1.5f))
                    }
                }
            }
        }

        match.stats.forEach { grp ->
            CardBox {
                Text(grp.group, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = UtdColors.TextPrimary)
                Spacer(Modifier.height(10.dp))
                grp.items.forEach { s ->
                    val tot = (kotlin.math.abs(s.h) + kotlin.math.abs(s.a)).coerceAtLeast(0.001)
                    val lp = (kotlin.math.abs(s.h) / tot).toFloat()
                    val fmt: (Double) -> String = { v ->
                        when (s.fmt) {
                            "pct" -> "${v}%"
                            "dec" -> String.format("%.2f", v)
                            else -> v.toInt().toString()
                        }
                    }
                    Column(Modifier.padding(vertical = 5.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(fmt(s.h), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            Text(s.label, color = UtdColors.TextMuted, fontSize = 11.5.sp)
                            Text(fmt(s.a), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                        Spacer(Modifier.height(4.dp))
                        Row(Modifier.fillMaxWidth().height(7.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            Box(
                                Modifier
                                    .weight(lp.coerceAtLeast(0.05f))
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(topStart = 50.dp, bottomStart = 50.dp))
                                    .background(UtdColors.BlueBright)
                            )
                            Box(
                                Modifier
                                    .weight((1f - lp).coerceAtLeast(0.05f))
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(topEnd = 50.dp, bottomEnd = 50.dp))
                                    .background(UtdColors.GarnetBright)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun H2HSection(match: MatchDetail) {
    val h = match.h2h
    val tot = (h.w + h.d + h.l).coerceAtLeast(1).toFloat()
    CardBox {
        Text(h.title, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = UtdColors.TextPrimary)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatPillBox("Man Utd Wins", "${h.w}", UtdColors.WinGreen, Modifier.weight(1f))
            StatPillBox("Draws", "${h.d}", UtdColors.DrawGray, Modifier.weight(1f))
            StatPillBox("Opponent", "${h.l}", UtdColors.LossRed, Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50))) {
            Box(Modifier.weight((h.w / tot).coerceAtLeast(0.02f)).fillMaxSize().background(UtdColors.WinGreen))
            if (h.d > 0) Box(Modifier.weight(h.d / tot).fillMaxSize().background(UtdColors.DrawGray))
            if (h.l > 0) Box(Modifier.weight(h.l / tot).fillMaxSize().background(UtdColors.LossRed))
        }
        Spacer(Modifier.height(10.dp))
        h.recent.forEach { r ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 5.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("${r.comp} · ${r.home} ${r.hs}–${r.`as`} ${r.away}", color = UtdColors.TextPrimary, fontSize = 12.sp)
                Box(
                    modifier = Modifier.size(22.dp).clip(RoundedCornerShape(6.dp)).background(UtdColors.formColor(r.res)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(r.res, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun StatPillBox(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Surface(modifier = modifier, shape = RoundedCornerShape(12.dp), color = color.copy(alpha = 0.14f), border = BorderStroke(1.dp, color.copy(alpha = 0.35f))) {
        Column(Modifier.padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, color = color, fontWeight = FontWeight.Black, fontSize = 20.sp)
            Text(label, color = UtdColors.TextMuted, fontSize = 10.sp)
        }
    }
}

@Composable
fun CardBox(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = UtdColors.Card,
        border = BorderStroke(1.dp, UtdColors.Border)
    ) {
        Column(Modifier.padding(14.dp)) { content() }
    }
}
