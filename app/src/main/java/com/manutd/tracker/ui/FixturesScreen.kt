package com.manutd.tracker.ui

import android.content.Intent
import android.provider.CalendarContract
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ModalBottomSheet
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
import com.manutd.tracker.data.FixtureItem

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FixturesScreen(
    feed: BarcelonaFeed,
    spoilersHidden: Boolean,
    onOpenMatch: (String) -> Unit
) {
    val context = LocalContext.current
    var compFilter by remember { mutableStateOf("ALL") }
    var statusFilter by remember { mutableStateOf("ALL") }
    var summaryFixture by remember { mutableStateOf<FixtureItem?>(null) }

    val filtered = feed.fixtures.filter { f ->
        val st = f.status.uppercase()
        (compFilter == "ALL" || f.comp == compFilter) &&
            (statusFilter == "ALL" ||
                (statusFilter == "UP" && st == "NS") ||
                (statusFilter == "FT" && st in com.manutd.tracker.data.MatchStateMachine.FINISHED_CODES))
    }
    val grouped = filtered.groupBy { it.month }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Spacer(Modifier.height(2.dp))
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("ALL" to "All", "Premier League" to "Premier League", "Champions League" to "UCL", "FA Cup" to "FA Cup", "EFL Cup" to "EFL Cup").forEach { (k, label) ->
                    FilterChip(selected = compFilter == k, onClick = { compFilter = k }, label = { Text(label, fontSize = 11.sp) })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("ALL" to "All", "UP" to "Upcoming", "FT" to "Results").forEach { (k, label) ->
                    FilterChip(selected = statusFilter == k, onClick = { statusFilter = k }, label = { Text(label, fontSize = 11.sp) })
                }
            }
        }

        grouped.forEach { (month, list) ->
            item {
                Text(month.uppercase(), color = UtdColors.Gold, fontWeight = FontWeight.ExtraBold, fontSize = 11.5.sp, modifier = Modifier.padding(top = 6.dp))
            }
            items(list, key = { it.id }) { f ->
                val detail = feed.matches[f.id]
                val hasFullReport = detail != null && (
                    detail.homeXI.isNotEmpty() || detail.events.isNotEmpty() ||
                        detail.commentary.isNotEmpty() || detail.stats.isNotEmpty()
                    )
                val isFin = f.status.uppercase() in com.manutd.tracker.data.MatchStateMachine.FINISHED_CODES
                FixtureRowCard(
                    f = f,
                    hasFullReport = hasFullReport,
                    spoilersHidden = spoilersHidden,
                    onClick = {
                        if (hasFullReport || f.status.uppercase() == "NS" || f.status.uppercase() in com.manutd.tracker.data.MatchStateMachine.LIVE_CODES) onOpenMatch(f.id)
                        else if (isFin) summaryFixture = f
                        else onOpenMatch(f.id)
                    },
                    onAddCalendar = {
                        runCatching {
                            val calIntent = Intent(Intent.ACTION_INSERT).apply {
                                data = CalendarContract.Events.CONTENT_URI
                                putExtra(CalendarContract.Events.TITLE, "${f.home} vs ${f.away} (${f.comp})")
                                putExtra(CalendarContract.Events.EVENT_LOCATION, f.venue)
                                putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, f.kickoffMillis)
                                putExtra(CalendarContract.EXTRA_EVENT_END_TIME, f.kickoffMillis + 2 * 3_600_000L)
                            }
                            context.startActivity(calIntent)
                        }
                    }
                )
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }

    summaryFixture?.let { f ->
        ModalBottomSheet(
            onDismissRequest = { summaryFixture = null },
            containerColor = UtdColors.Card
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("${f.comp.uppercase()} · ${f.round}", color = UtdColors.Gold, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                    if (!spoilersHidden && f.res != null) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(UtdColors.formColor(f.res))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            val word = when (f.res) { "W" -> "WIN"; "D" -> "DRAW"; else -> "LOSS" }
                            Text(word, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 10.sp)
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Image(painter = painterResource(CrestResolver.resForTeam(f.home)), contentDescription = f.home, contentScale = ContentScale.Fit, modifier = Modifier.size(40.dp))
                        Spacer(Modifier.height(4.dp))
                        Text(f.home, color = UtdColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(
                        if (spoilersHidden) "? – ?" else f.scoreText,
                        color = Color.White,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 28.sp,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Image(painter = painterResource(CrestResolver.resForTeam(f.away)), contentDescription = f.away, contentScale = ContentScale.Fit, modifier = Modifier.size(40.dp))
                        Spacer(Modifier.height(4.dp))
                        Text(f.away, color = UtdColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Surface(shape = RoundedCornerShape(12.dp), color = UtdColors.Bg, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text("Kickoff (IST): ${f.dateIST} · ${f.timeIST}", color = UtdColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text("Venue: ${f.venue}", color = UtdColors.TextMuted, fontSize = 12.sp)
                        if (!spoilersHidden && !f.scorers.isNullOrBlank()) {
                            Text("Scorers: ${f.scorers}", color = Color(0xFF4ADE80), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                Text(
                    "Full starting XIs, coaches, and minute-by-minute substitutions are bundled for featured match reports (Sunderland preview, Nottingham Forest, Arsenal, and RB Leipzig).",
                    color = UtdColors.TextMuted,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp
                )
                Spacer(Modifier.height(22.dp))
            }
        }
    }
}

@Composable
private fun FixtureRowCard(
    f: FixtureItem,
    hasFullReport: Boolean,
    spoilersHidden: Boolean,
    onClick: () -> Unit,
    onAddCalendar: () -> Unit
) {
    val isLive = f.status.uppercase() in com.manutd.tracker.data.MatchStateMachine.LIVE_CODES
    val isFinished = f.status.uppercase() in com.manutd.tracker.data.MatchStateMachine.FINISHED_CODES
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        shape = RoundedCornerShape(16.dp),
        color = UtdColors.Card,
        border = BorderStroke(
            width = 1.dp,
            color = when {
                isLive -> Color(0xAAEF4444)
                !spoilersHidden && f.status != "NS" && f.res != null -> UtdColors.formColor(f.res).copy(alpha = 0.55f)
                else -> UtdColors.Border
            }
        )
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("${f.dateIST} · ${f.timeIST}", color = UtdColors.TextMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${f.comp} · ${f.round}", color = UtdColors.TextMuted, fontSize = 10.5.sp)
                    if (isLive) {
                        val liveBadge = if (f.status.equals("HT", true)) "● HT ${f.liveClock.orEmpty()}".trim() else "● LIVE ${f.liveClock.orEmpty()}".trim()
                        Surface(shape = RoundedCornerShape(50), color = Color(0x44EF4444)) {
                            Text(liveBadge, color = Color(0xFFFCA5A5), fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                        }
                    } else if (hasFullReport) {
                        Surface(shape = RoundedCornerShape(50), color = UtdColors.BlueBright.copy(alpha = 0.25f)) {
                            Text("Full Report ›", color = Color(0xFFFCA5A5), fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                        }
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Image(painter = painterResource(CrestResolver.resForTeam(f.home)), contentDescription = f.home, contentScale = ContentScale.Fit, modifier = Modifier.size(26.dp))
                    Text(f.home, color = UtdColors.TextPrimary, fontWeight = if (f.home.contains("Manchester United")) FontWeight.Black else FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isLive) Color(0x33EF4444) else UtdColors.Bg)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    val label = when {
                        f.status == "NS" -> "VS"
                        f.status == "POSTP" -> "POSTP"
                        f.status == "CANC" || f.status == "ABD" -> "CANC"
                        isLive && (f.hs == null || f.`as` == null) -> "LIVE"
                        spoilersHidden && !isLive -> "? – ?"
                        else -> f.scoreText
                    }
                    Text(label, color = if (isLive) Color(0xFFFCA5A5) else if (f.status == "NS") UtdColors.Gold else Color.White, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace, fontSize = 12.5.sp)
                }

                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.End) {
                    Text(f.away, color = UtdColors.TextPrimary, fontWeight = if (f.away.contains("Manchester United")) FontWeight.Black else FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.width(8.dp))
                    Image(painter = painterResource(CrestResolver.resForTeam(f.away)), contentDescription = f.away, contentScale = ContentScale.Fit, modifier = Modifier.size(26.dp))
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                if (f.status == "NS") {
                    Text(f.venue, color = UtdColors.TextMuted, fontSize = 11.sp, maxLines = 1, modifier = Modifier.weight(1f))
                    Text("📅 Add to Calendar", color = UtdColors.BlueBright, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { onAddCalendar() })
                } else {
                    Text(if (spoilersHidden && !isLive) "Result hidden (Spoiler-Free)" else (f.scorers ?: if (isLive) "Tap for live commentary & stats" else "Tap for match summary"), color = UtdColors.TextMuted, fontSize = 11.sp, maxLines = 1, modifier = Modifier.weight(1f))
                    f.res?.takeIf { !spoilersHidden && !isLive }?.let { r ->
                        Box(
                            modifier = Modifier.size(20.dp).clip(RoundedCornerShape(5.dp)).background(UtdColors.formColor(r)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(r, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 10.sp)
                        }
                    }
                }
            }
        }
    }
}
