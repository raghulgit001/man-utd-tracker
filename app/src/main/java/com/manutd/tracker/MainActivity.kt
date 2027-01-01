package com.manutd.tracker

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.Newspaper
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SportsSoccer
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.manutd.tracker.data.ClubRepository
import com.manutd.tracker.data.DemoPhase
import com.manutd.tracker.data.LiveMatchClient
import com.manutd.tracker.data.MatchStateMachine
import com.manutd.tracker.data.NewsSyncWorker
import com.manutd.tracker.data.TransferWindowDemo
import com.manutd.tracker.data.WidgetPrefs
import com.manutd.tracker.ui.FixturesScreen
import com.manutd.tracker.ui.HomeScreen
import com.manutd.tracker.ui.ManUtdTheme
import com.manutd.tracker.ui.NewsScreen
import com.manutd.tracker.ui.TablesSquadScreen
import com.manutd.tracker.ui.UtdColors
import com.manutd.tracker.ui.WidgetLabScreen
import com.manutd.tracker.widget.BarcelonaWidgetUpdater
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val deepLinkMatchIdState = mutableStateOf<String?>(null)
    private val deepLinkNewsIdState = mutableStateOf<String?>(null)
    private val openNewsTabTriggerState = mutableStateOf(false)
    private val resumeTickState = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIncomingIntent(intent)
        runCatching { BarcelonaWidgetUpdater.updateAll(this) }
        runCatching { NewsSyncWorker.schedule(this) }

        val initialFeed = runCatching { ClubRepository.loadFeed(this) }.getOrNull()
        val initialSpoilers = runCatching { WidgetPrefs.isAppSpoilerHidden(this) }.getOrDefault(false)

        setContent {
            ManUtdTheme {
                if (initialFeed == null) {
                    Box(
                        modifier = Modifier.fillMaxSize().background(UtdColors.Bg),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Unable to load Red Devils data.", color = UtdColors.TextPrimary)
                    }
                } else {
                    ManUtdApp(
                        initialFeed = initialFeed,
                        initialSpoilersHidden = initialSpoilers,
                        deepLinkMatchId = deepLinkMatchIdState.value,
                        deepLinkNewsId = deepLinkNewsIdState.value,
                        openNewsTab = openNewsTabTriggerState.value,
                        resumeTick = resumeTickState.intValue,
                        onDeepLinkConsumed = { deepLinkMatchIdState.value = null },
                        onNewsDeepLinkConsumed = { openNewsTabTriggerState.value = false },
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
        handleIncomingIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        resumeTickState.intValue += 1
        runCatching { BarcelonaWidgetUpdater.updateAll(this) }
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val isNews = intent.data?.host.equals("news", ignoreCase = true) ||
            intent.getStringExtra(BarcelonaWidgetUpdater.EXTRA_TAB).equals("news", ignoreCase = true)
        if (isNews) {
            deepLinkNewsIdState.value = intent.getStringExtra(BarcelonaWidgetUpdater.EXTRA_NEWS_ID)
                ?.takeIf { it.isNotBlank() }
                ?: intent.data?.getQueryParameter("id")?.takeIf { it.isNotBlank() }
            openNewsTabTriggerState.value = true
            return
        }
        val matchId = intent.getStringExtra(BarcelonaWidgetUpdater.EXTRA_MATCH_ID)
            ?.takeIf { it.isNotBlank() }
            ?: intent.data?.getQueryParameter("id")?.takeIf { it.isNotBlank() }
        if (!matchId.isNullOrBlank()) {
            deepLinkMatchIdState.value = matchId
        }
    }
}

@Composable
private fun ManUtdApp(
    initialFeed: com.manutd.tracker.data.BarcelonaFeed,
    initialSpoilersHidden: Boolean,
    deepLinkMatchId: String?,
    deepLinkNewsId: String?,
    openNewsTab: Boolean,
    resumeTick: Int,
    onDeepLinkConsumed: () -> Unit,
    onNewsDeepLinkConsumed: () -> Unit,
    onToggleSpoilers: (Boolean) -> Unit,
    onReloadFeed: () -> com.manutd.tracker.data.BarcelonaFeed
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var feed by remember { mutableStateOf(initialFeed) }
    var activeTab by remember { mutableIntStateOf(0) } // 0 Match, 1 Fixtures, 2 Tables, 3 News, 4 Widgets
    var selectedMatchId by remember {
        mutableStateOf(
            MatchStateMachine.resolveActiveMatchId(
                initialFeed.fixtures,
                System.currentTimeMillis(),
                initialFeed.matches.keys,
                initialFeed.fixtures.firstOrNull()?.id ?: initialFeed.matches.keys.firstOrNull() ?: ""
            )
        )
    }
    var userManuallyPickedMatch by remember { mutableStateOf(false) }
    var highlightedNewsId by remember { mutableStateOf<String?>(null) }
    var spoilersHidden by remember { mutableStateOf(initialSpoilersHidden) }
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var isRefreshing by remember { mutableStateOf(false) }
    var isOffline by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(WidgetPrefs.loadWidgetSettings(context)) }

    LaunchedEffect(Unit) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            if (nowMillis % 3000L < 1000L) {
                settings = WidgetPrefs.loadWidgetSettings(context)
            }
            delay(1000L)
        }
    }

    LaunchedEffect(resumeTick) {
        if (resumeTick > 0) {
            val ok = LiveMatchClient.refreshAll(context, force = false)
            isOffline = LiveMatchClient.isOfflineError
            if (ok) {
                val refreshed = onReloadFeed()
                feed = refreshed
                if (!userManuallyPickedMatch && deepLinkMatchId.isNullOrBlank()) {
                    selectedMatchId = MatchStateMachine.resolveActiveMatchId(
                        refreshed.fixtures,
                        System.currentTimeMillis(),
                        refreshed.matches.keys,
                        selectedMatchId
                    )
                }
                runCatching { BarcelonaWidgetUpdater.updateAll(context) }
            }
        }
    }

    LaunchedEffect(Unit) {
        var firstPass = true
        while (true) {
            val now = System.currentTimeMillis()
            val overlay = LiveMatchClient.loadCachedOverlay(context)
            if (firstPass || LiveMatchClient.isInActiveWindow(feed.fixtures, overlay, now)) {
                val ok = if (firstPass) {
                    LiveMatchClient.refreshAll(context, force = true)
                } else {
                    val mRes = LiveMatchClient.refreshFromEspn(context, minIntervalMs = 25_000L)
                    val fresh = mRes.getOrNull()
                    if (fresh != null && fresh.statusCode in MatchStateMachine.FINISHED_CODES) {
                        LiveMatchClient.refreshStandings(context, minIntervalMs = 60_000L)
                    }
                    mRes.isSuccess
                }
                isOffline = LiveMatchClient.isOfflineError
                if (ok) {
                    val refreshed = onReloadFeed()
                    feed = refreshed
                    if (!userManuallyPickedMatch && deepLinkMatchId.isNullOrBlank()) {
                        selectedMatchId = MatchStateMachine.resolveActiveMatchId(
                            refreshed.fixtures,
                            System.currentTimeMillis(),
                            refreshed.matches.keys,
                            selectedMatchId
                        )
                    }
                    runCatching { BarcelonaWidgetUpdater.updateAll(context) }
                }
                firstPass = false
            }
            delay(30_000L)
        }
    }

    LaunchedEffect(deepLinkMatchId) {
        if (!deepLinkMatchId.isNullOrBlank()) {
            if (feed.matches.containsKey(deepLinkMatchId)) {
                selectedMatchId = deepLinkMatchId
                userManuallyPickedMatch = true
            }
            activeTab = 0
            onDeepLinkConsumed()
        }
    }

    LaunchedEffect(openNewsTab, deepLinkNewsId) {
        if (openNewsTab) {
            highlightedNewsId = deepLinkNewsId
            activeTab = 3
            onNewsDeepLinkConsumed()
        }
    }

    val isDemoActive = settings.demoPhase != DemoPhase.REAL || settings.transferWindowDemo != TransferWindowDemo.AUTO

    Scaffold(
        containerColor = UtdColors.Bg,
        topBar = {
            Column {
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
                                    text = "Red Devils",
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

                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Surface(
                                shape = RoundedCornerShape(99.dp),
                                color = UtdColors.CardElevated
                            ) {
                                IconButton(
                                    onClick = {
                                        if (isRefreshing) return@IconButton
                                        isRefreshing = true
                                        scope.launch {
                                            val ok = LiveMatchClient.refreshAll(context, force = true)
                                            runCatching { ClubRepository.refreshFromRemote(context) }
                                            isOffline = LiveMatchClient.isOfflineError
                                            if (ok) {
                                                val refreshed = onReloadFeed()
                                                feed = refreshed
                                                if (!userManuallyPickedMatch) {
                                                    selectedMatchId = MatchStateMachine.resolveActiveMatchId(
                                                        refreshed.fixtures,
                                                        System.currentTimeMillis(),
                                                        refreshed.matches.keys,
                                                        selectedMatchId
                                                    )
                                                }
                                                runCatching { BarcelonaWidgetUpdater.updateAll(context) }
                                            }
                                            isRefreshing = false
                                        }
                                    },
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    if (isRefreshing) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            color = UtdColors.Gold,
                                            strokeWidth = 2.dp
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.Refresh,
                                            contentDescription = "Refresh live data",
                                            tint = UtdColors.TextMuted,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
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
                if (isDemoActive) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF78350F))
                            .clickable {
                                val reset = settings.copy(demoPhase = DemoPhase.REAL, transferWindowDemo = TransferWindowDemo.AUTO)
                                WidgetPrefs.saveWidgetSettings(context, reset)
                                settings = reset
                                runCatching { BarcelonaWidgetUpdater.updateAll(context) }
                            }
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Widget preview/demo mode active", color = Color(0xFFFDE68A), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Text("Reset to Live ›", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
                if (isOffline) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF3F1D24))
                            .padding(horizontal = 14.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Offline · showing cached data", color = Color(0xFFFCA5A5), fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                        Text("Tap ↻ to retry", color = UtdColors.TextMuted, fontSize = 10.5.sp)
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
                    label = { Text("Match", fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1) },
                    colors = navColors
                )
                NavigationBarItem(
                    selected = activeTab == 1,
                    onClick = { activeTab = 1 },
                    icon = { Icon(Icons.Rounded.CalendarMonth, contentDescription = "Fixtures") },
                    label = { Text("Fixtures", fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1) },
                    colors = navColors
                )
                NavigationBarItem(
                    selected = activeTab == 2,
                    onClick = { activeTab = 2 },
                    icon = { Icon(Icons.Rounded.Leaderboard, contentDescription = "Tables") },
                    label = { Text("Tables", fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1) },
                    colors = navColors
                )
                NavigationBarItem(
                    selected = activeTab == 3,
                    onClick = { activeTab = 3 },
                    icon = { Icon(Icons.Rounded.Newspaper, contentDescription = "News") },
                    label = { Text("News", fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1) },
                    colors = navColors
                )
                NavigationBarItem(
                    selected = activeTab == 4,
                    onClick = { activeTab = 4 },
                    icon = { Icon(Icons.Rounded.Widgets, contentDescription = "Widgets") },
                    label = { Text("Widgets", fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1) },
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
                    onSelectMatch = { id ->
                        selectedMatchId = id
                        userManuallyPickedMatch = true
                    },
                    onOpenFixtures = { activeTab = 1 }
                )
                1 -> FixturesScreen(
                    feed = feed,
                    spoilersHidden = spoilersHidden,
                    onOpenMatch = { id ->
                        if (feed.matches.containsKey(id)) {
                            selectedMatchId = id
                            userManuallyPickedMatch = true
                        }
                        activeTab = 0
                    }
                )
                2 -> TablesSquadScreen(feed = feed)
                3 -> NewsScreen(
                    feed = feed,
                    nowMillis = nowMillis,
                    highlightedNewsId = highlightedNewsId,
                    onClearHighlight = { highlightedNewsId = null },
                    onFeedReloaded = { feed = onReloadFeed() }
                )
                4 -> WidgetLabScreen(
                    feed = feed,
                    nowMillis = nowMillis,
                    onFeedReloaded = { feed = onReloadFeed() }
                )
            }
        }
    }
}
