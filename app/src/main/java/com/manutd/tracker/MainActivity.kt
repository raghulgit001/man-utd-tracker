package com.manutd.tracker

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Leaderboard
import androidx.compose.material.icons.rounded.SportsSoccer
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.manutd.tracker.data.ClubRepository
import com.manutd.tracker.data.MatchStateMachine
import com.manutd.tracker.data.WidgetPrefs
import com.manutd.tracker.ui.UtdColors
import com.manutd.tracker.ui.ManUtdTheme
import com.manutd.tracker.ui.FixturesScreen
import com.manutd.tracker.ui.HomeScreen
import com.manutd.tracker.ui.TablesSquadScreen
import com.manutd.tracker.ui.WidgetLabScreen
import com.manutd.tracker.widget.BarcelonaWidgetUpdater
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private val deepLinkMatchIdState = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        deepLinkMatchIdState.value = extractMatchId(intent)
        runCatching { BarcelonaWidgetUpdater.updateAll(this) }

        val initialFeed = runCatching { ClubRepository.loadFeed(this) }.getOrNull()
        val initialSpoilers = runCatching { WidgetPrefs.isAppSpoilerHidden(this) }.getOrDefault(false)

        setContent {
            ManUtdTheme {
                if (initialFeed == null) {
                    Box(
                        modifier = Modifier.fillMaxSize().background(UtdColors.Bg),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Unable to load Man Utd FC data.", color = UtdColors.TextPrimary)
                    }
                } else {
                    ManUtdApp(
                        initialFeed = initialFeed,
                        initialSpoilersHidden = initialSpoilers,
                        deepLinkMatchId = deepLinkMatchIdState.value,
                        onDeepLinkConsumed = { deepLinkMatchIdState.value = null },
                        onToggleSpoilers = { next ->
                            runCatching { WidgetPrefs.setAppSpoilerHidden(this, next) }
                        },
                        onReloadFeed = {
                            runCatching { ClubRepository.loadFeed(this, forceReload = true) }.getOrDefault(initialFeed)
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val id = extractMatchId(intent)
        if (!id.isNullOrBlank()) {
            deepLinkMatchIdState.value = id
        }
    }

    override fun onResume() {
        super.onResume()
        runCatching { BarcelonaWidgetUpdater.updateAll(this) }
    }

    private fun extractMatchId(intent: Intent?): String? {
        if (intent == null) return null
        return intent.getStringExtra(BarcelonaWidgetUpdater.EXTRA_MATCH_ID)
            ?.takeIf { it.isNotBlank() }
            ?: intent.data?.getQueryParameter("id")?.takeIf { it.isNotBlank() }
    }
}

@Composable
private fun ManUtdApp(
    initialFeed: com.manutd.tracker.data.BarcelonaFeed,
    initialSpoilersHidden: Boolean,
    deepLinkMatchId: String?,
    onDeepLinkConsumed: () -> Unit,
    onToggleSpoilers: (Boolean) -> Unit,
    onReloadFeed: () -> com.manutd.tracker.data.BarcelonaFeed
) {
    var feed by remember { mutableStateOf(initialFeed) }
    var activeTab by remember { mutableIntStateOf(0) } // 0 Match, 1 Fixtures, 2 Tables, 3 Widgets
    var selectedMatchId by remember { mutableStateOf("mun-sun") }
    var spoilersHidden by remember { mutableStateOf(initialSpoilersHidden) }
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            delay(1000L)
        }
    }

    LaunchedEffect(deepLinkMatchId) {
        if (!deepLinkMatchId.isNullOrBlank()) {
            if (feed.matches.containsKey(deepLinkMatchId)) {
                selectedMatchId = deepLinkMatchId
            }
            activeTab = 0
            onDeepLinkConsumed()
        }
    }

    Scaffold(
        containerColor = UtdColors.Bg,
        topBar = {
            Surface(
                color = UtdColors.Card,
                shadowElevation = 4.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(R.drawable.crest_man_utd),
                            contentDescription = "Manchester United crest",
                            modifier = Modifier.size(34.dp),
                            contentScale = ContentScale.Fit
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Man Utd FC",
                                color = UtdColors.TextPrimary,
                                fontWeight = FontWeight.Black,
                                fontSize = 17.sp
                            )
                            Text(
                                text = "${MatchStateMachine.formatIstClock(nowMillis)} IST",
                                color = UtdColors.Gold,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Surface(
                            shape = RoundedCornerShape(99.dp),
                            color = if (spoilersHidden) UtdColors.DrawAmber.copy(alpha = 0.22f) else UtdColors.CardElevated
                        ) {
                            IconButton(
                                onClick = {
                                    val next = !spoilersHidden
                                    spoilersHidden = next
                                    onToggleSpoilers(next)
                                },
                                modifier = Modifier.size(38.dp)
                            ) {
                                Icon(
                                    imageVector = if (spoilersHidden) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = if (spoilersHidden) "Show scores" else "Hide spoilers",
                                    tint = if (spoilersHidden) UtdColors.Gold else UtdColors.TextMuted,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        bottomBar = {
            NavigationBar(
                containerColor = UtdColors.Card,
                contentColor = UtdColors.TextPrimary
            ) {
                val navColors = NavigationBarItemDefaults.colors(
                    selectedIconColor = Color.White,
                    selectedTextColor = UtdColors.Gold,
                    indicatorColor = UtdColors.Blue,
                    unselectedIconColor = UtdColors.TextMuted,
                    unselectedTextColor = UtdColors.TextMuted
                )
                NavigationBarItem(
                    selected = activeTab == 0,
                    onClick = { activeTab = 0 },
                    icon = { Icon(Icons.Rounded.SportsSoccer, contentDescription = "Match") },
                    label = { Text("Match", fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                    colors = navColors
                )
                NavigationBarItem(
                    selected = activeTab == 1,
                    onClick = { activeTab = 1 },
                    icon = { Icon(Icons.Rounded.CalendarMonth, contentDescription = "Fixtures") },
                    label = { Text("Fixtures", fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                    colors = navColors
                )
                NavigationBarItem(
                    selected = activeTab == 2,
                    onClick = { activeTab = 2 },
                    icon = { Icon(Icons.Rounded.Leaderboard, contentDescription = "Tables") },
                    label = { Text("Tables", fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                    colors = navColors
                )
                NavigationBarItem(
                    selected = activeTab == 3,
                    onClick = { activeTab = 3 },
                    icon = { Icon(Icons.Rounded.Widgets, contentDescription = "Widgets") },
                    label = { Text("Widgets", fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                    colors = navColors
                )
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            when (activeTab) {
                0 -> HomeScreen(
                    feed = feed,
                    nowMillis = nowMillis,
                    selectedMatchId = selectedMatchId,
                    spoilersHidden = spoilersHidden,
                    onSelectMatch = { id -> selectedMatchId = id },
                    onOpenFixtures = { activeTab = 1 }
                )
                1 -> FixturesScreen(
                    feed = feed,
                    spoilersHidden = spoilersHidden,
                    onOpenMatch = { id ->
                        if (feed.matches.containsKey(id)) selectedMatchId = id
                        activeTab = 0
                    }
                )
                2 -> TablesSquadScreen(feed = feed)
                3 -> WidgetLabScreen(
                    feed = feed,
                    nowMillis = nowMillis,
                    onFeedReloaded = { feed = onReloadFeed() }
                )
            }
        }
    }
}
