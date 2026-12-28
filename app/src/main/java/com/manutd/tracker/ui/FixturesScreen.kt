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
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.manutd.tracker.data.BarcelonaFeed
import com.manutd.tracker.data.CrestResolver
import com.manutd.tracker.data.FixtureItem

@Composable
fun FixturesScreen(
    feed: BarcelonaFeed,
    spoilersHidden: Boolean,
    onOpenMatch: (String) -> Unit
) {
    val context = LocalContext.current
    var compFilter by remember { mutableStateOf("ALL") }
    var statusFilter by remember { mutableStateOf("ALL") }

    val filtered = feed.fixtures.filter { f ->
        (compFilter == "ALL" || f.comp == compFilter) &&
            (statusFilter == "ALL" || (statusFilter == "UP" && f.status == "NS") || (statusFilter == "FT" && f.status == "FT"))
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
                FixtureRowCard(
                    f = f,
                    spoilersHidden = spoilersHidden,
                    onClick = { f.detailId?.let(onOpenMatch) },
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
}

@Composable
private fun FixtureRowCard(
    f: FixtureItem,
    spoilersHidden: Boolean,
    onClick: () -> Unit,
    onAddCalendar: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = f.detailId != null) { onClick() },
        shape = RoundedCornerShape(16.dp),
        color = UtdColors.Card,
        border = BorderStroke(
            width = 1.dp,
            color = if (!spoilersHidden && f.status != "NS" && f.res != null) UtdColors.formColor(f.res).copy(alpha = 0.55f) else UtdColors.Border
        )
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${f.dateIST} · ${f.timeIST}", color = UtdColors.TextMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                Text("${f.comp} · ${f.round}", color = UtdColors.TextMuted, fontSize = 10.5.sp)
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
                        .background(UtdColors.Bg)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    val label = if (f.status == "NS") "VS" else if (spoilersHidden) "? – ?" else f.scoreText
                    Text(label, color = if (f.status == "NS") UtdColors.Gold else Color.White, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace, fontSize = 12.5.sp)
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
                    Text(if (spoilersHidden) "Result hidden (Spoiler-Free)" else (f.scorers ?: ""), color = UtdColors.TextMuted, fontSize = 11.sp, maxLines = 1, modifier = Modifier.weight(1f))
                    f.res?.takeIf { !spoilersHidden }?.let { r ->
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
