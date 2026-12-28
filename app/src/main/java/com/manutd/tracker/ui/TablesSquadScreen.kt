package com.manutd.tracker.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.manutd.tracker.data.BarcelonaFeed
import com.manutd.tracker.data.CrestResolver
import com.manutd.tracker.data.LeaderItem
import com.manutd.tracker.data.SquadPlayer
import com.manutd.tracker.data.StandingRow

@Composable
fun TablesSquadScreen(feed: BarcelonaFeed) {
    var tableTab by remember { mutableStateOf("PREM") } // PREM, UCL
    var posFilter by remember { mutableStateOf("ALL") } // ALL, GK, DF, MF, FW

    val activeRows = if (tableTab == "PREM") feed.leagueTable else feed.uclTable
    val filteredSquad = remember(feed.squad, posFilter) {
        if (posFilter == "ALL") feed.squad else feed.squad.filter { matchesPosition(it.pos, posFilter) }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(UtdColors.Bg)
            .padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { Spacer(Modifier.height(6.dp)) }

        // 4-Front Season Roadmap
        item {
            Text(
                text = "SEASON ${feed.season} · ${feed.coach.uppercase()}",
                color = UtdColors.TextMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RoadmapCard(
                    title = "PREMIER LG",
                    main = "#${feed.leaguePos} · ${feed.leaguePts} pts",
                    sub = "${feed.leagueGap} lead",
                    accent = UtdColors.BlueBright,
                    modifier = Modifier.weight(1f)
                )
                RoadmapCard(
                    title = "CHAMPIONS LG",
                    main = feed.uclWidgetText,
                    sub = if (feed.uclPhase.equals("LEAGUE", ignoreCase = true)) "League phase" else "Knockout stage",
                    accent = UtdColors.Gold,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RoadmapCard(
                    title = "FA CUP",
                    main = feed.cup1Status,
                    sub = feed.cup1Note,
                    accent = UtdColors.WinGreen,
                    modifier = Modifier.weight(1f)
                )
                RoadmapCard(
                    title = "SUPERFA CUP",
                    main = feed.cup2Status,
                    sub = feed.cup2Note,
                    accent = UtdColors.GarnetBright,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Toggleable Standings Table
        item {
            CardBox {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (tableTab == "PREM") "Premier League Standings" else "UCL League Phase",
                        color = UtdColors.TextPrimary,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 15.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ToggleChip(label = "Premier League", selected = tableTab == "PREM") { tableTab = "PREM" }
                        ToggleChip(label = "UCL", selected = tableTab == "UCL") { tableTab = "UCL" }
                    }
                }
                Spacer(Modifier.height(10.dp))

                // Table header
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Spacer(Modifier.width(4.dp))
                    Text("#", color = UtdColors.TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(22.dp))
                    Text("CLUB", color = UtdColors.TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text("P", color = UtdColors.TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.width(24.dp))
                    if (tableTab == "PREM") {
                        Text("W-D-L", color = UtdColors.TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.width(44.dp))
                        Text("GD", color = UtdColors.TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.width(34.dp))
                    } else {
                        Text("GD", color = UtdColors.TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.width(34.dp))
                    }
                    Text("PTS", color = UtdColors.TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.End, modifier = Modifier.width(32.dp))
                }
                HorizontalDivider(color = UtdColors.Border)

                activeRows.forEach { row ->
                    StandingRowItem(row = row, isPrem = tableTab == "PREM")
                }

                Spacer(Modifier.height(8.dp))
                if (tableTab == "PREM") {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        LegendDot(Color(0xFF3B82F6), "UCL")
                        LegendDot(Color(0xFFF59E0B), "UEL")
                        LegendDot(Color(0xFF10B981), "UECL")
                        LegendDot(Color(0xFFDC2626), "Rel")
                    }
                } else {
                    Text(
                        text = "Top 8 advance directly to Round of 16 · 9th–24th enter knockout play-offs.",
                        color = UtdColors.TextMuted,
                        fontSize = 11.sp
                    )
                }
            }
        }

        // Season Leaders
        if (feed.leaders.isNotEmpty()) {
            item {
                Text(
                    text = "SEASON LEADERS",
                    color = UtdColors.TextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    feed.leaders.chunked(2).forEach { pair ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { leader ->
                                LeaderCard(leader, Modifier.weight(1f))
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        // 2026 Calendar Year Highlights
        if (feed.yearStats.isNotEmpty()) {
            item {
                CardBox {
                    Text(
                        text = "2026 Calendar-Year Highlights",
                        color = UtdColors.TextPrimary,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 15.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    feed.yearStats.chunked(2).forEach { pair ->
                        Row(
                            Modifier.fillMaxWidth().padding(bottom = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            pair.forEach { stat ->
                                Surface(
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp),
                                    color = UtdColors.CardElevated,
                                    border = BorderStroke(1.dp, UtdColors.Border)
                                ) {
                                    Column(Modifier.padding(10.dp)) {
                                        Text(stat.value, color = UtdColors.Gold, fontWeight = FontWeight.Black, fontSize = 18.sp, fontFamily = FontFamily.Monospace)
                                        Text(stat.label, color = UtdColors.TextMuted, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        // Squad header + position filter chips
        item {
            Spacer(Modifier.height(2.dp))
            Text(
                text = "FIRST TEAM SQUAD (${filteredSquad.size})",
                color = UtdColors.TextMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("ALL", "GK", "DF", "MF", "FW").forEach { code ->
                    ToggleChip(label = code, selected = posFilter == code) { posFilter = code }
                }
            }
        }

        items(filteredSquad, key = { "${it.num}_${it.name}" }) { player ->
            SquadPlayerRow(player)
        }

        item { Spacer(Modifier.height(18.dp)) }
    }
}

@Composable
private fun RoadmapCard(title: String, main: String, sub: String, accent: Color, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = UtdColors.Card,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.42f))
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(accent))
                Text(title, color = UtdColors.TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
            Spacer(Modifier.height(5.dp))
            Text(main, color = UtdColors.TextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, color = accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

@Composable
private fun ToggleChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, fontSize = 11.sp, fontWeight = FontWeight.Bold) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = UtdColors.Blue,
            selectedLabelColor = Color.White,
            containerColor = UtdColors.CardElevated,
            labelColor = UtdColors.TextMuted
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = UtdColors.Border,
            selectedBorderColor = UtdColors.BlueBright
        )
    )
}

@Composable
private fun StandingRowItem(row: StandingRow, isPrem: Boolean) {
    val isUtd = row.team.contains("Manchester United", ignoreCase = true)
    val zoneColor = when (row.zone?.lowercase()) {
        "ucl", "r16" -> Color(0xFF3B82F6)
        "uel", "playoff" -> Color(0xFFF59E0B)
        "uecl" -> Color(0xFF10B981)
        "rel", "elim" -> Color(0xFFDC2626)
        else -> Color.Transparent
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (isUtd) UtdColors.Blue.copy(alpha = 0.22f) else Color.Transparent, RoundedCornerShape(8.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.width(3.dp).height(26.dp).background(zoneColor, RoundedCornerShape(2.dp)))
            Spacer(Modifier.width(4.dp))
            Text(
                text = row.pos.toString(),
                color = if (isUtd) UtdColors.Gold else UtdColors.TextMuted,
                fontSize = 11.sp,
                fontWeight = if (isUtd) FontWeight.Black else FontWeight.SemiBold,
                modifier = Modifier.width(20.dp)
            )
            Image(
                painter = painterResource(CrestResolver.resForTeam(row.team)),
                contentDescription = row.team,
                modifier = Modifier.size(18.dp),
                contentScale = ContentScale.Fit
            )
            Spacer(Modifier.width(6.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = row.team,
                    color = if (isUtd) Color.White else UtdColors.TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = if (isUtd) FontWeight.ExtraBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!row.note.isNullOrBlank()) {
                    Text(row.note, color = UtdColors.TextMuted, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                } else if (isUtd && row.form.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.padding(top = 2.dp)) {
                        row.form.takeLast(5).forEach { code ->
                            Box(
                                modifier = Modifier
                                    .size(13.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(UtdColors.formColor(code)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(code, color = Color.White, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
            Text("${row.p}", color = UtdColors.TextMuted, fontSize = 11.sp, textAlign = TextAlign.Center, modifier = Modifier.width(22.dp))
            if (isPrem) {
                Text(
                    text = "${row.w}-${row.d}-${row.l}",
                    color = UtdColors.TextMuted,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(44.dp)
                )
                Text(
                    text = row.gd,
                    color = UtdColors.TextPrimary,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(34.dp)
                )
            } else {
                Text(
                    text = row.gd,
                    color = UtdColors.TextPrimary,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(34.dp)
                )
            }
            Text(
                text = "${row.pts}",
                color = if (isUtd) UtdColors.Gold else UtdColors.TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.End,
                modifier = Modifier.width(30.dp)
            )
            Spacer(Modifier.width(4.dp))
        }
        HorizontalDivider(color = UtdColors.Border.copy(alpha = 0.5f))
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Text(label, color = UtdColors.TextMuted, fontSize = 10.sp)
    }
}

@Composable
private fun LeaderCard(leader: LeaderItem, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = UtdColors.Card,
        border = BorderStroke(1.dp, UtdColors.Border)
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(leader.title.uppercase(), color = UtdColors.TextMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Spacer(Modifier.height(4.dp))
            Text(leader.value, color = UtdColors.Gold, fontWeight = FontWeight.Black, fontSize = 20.sp, fontFamily = FontFamily.Monospace)
            Text(leader.name, color = UtdColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (leader.sub.isNotBlank()) {
                Text(leader.sub, color = UtdColors.TextMuted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun SquadPlayerRow(player: SquadPlayer) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = UtdColors.Card,
        border = BorderStroke(1.dp, UtdColors.Border)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(UtdColors.Blue.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (player.num > 0) "${player.num}" else "—",
                    color = Color.White,
                    fontWeight = FontWeight.Black,
                    fontSize = 14.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(player.name, color = UtdColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${player.pos} · ${player.nat} · ${player.age}y", color = UtdColors.TextMuted, fontSize = 11.sp)
                if (player.note.isNotBlank()) {
                    Text(player.note, color = UtdColors.BlueBright, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("${player.apps} apps", color = UtdColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                Text(
                    text = if (player.pos.contains("GK", true)) "to ${player.ends}" else "${player.goals}G · to ${player.ends}",
                    color = if (player.goals > 0) UtdColors.Gold else UtdColors.TextMuted,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}

private fun matchesPosition(pos: String, filter: String): Boolean {
    val p = pos.uppercase()
    return when (filter) {
        "GK" -> p.contains("GK")
        "DF" -> p.contains("CB") || p.contains("LB") || p.contains("RB") || p.contains("DF") || p.contains("FB")
        "MF" -> p.contains("CM") || p.contains("DM") || p.contains("AM") || p.contains("MF") || p.contains("MID")
        "FW" -> p.contains("FW") || p.contains("ST") || p.contains("RW") || p.contains("LW") || p.contains("CF")
        else -> true
    }
}
