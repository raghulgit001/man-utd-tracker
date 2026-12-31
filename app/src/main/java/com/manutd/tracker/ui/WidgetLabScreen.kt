package com.manutd.tracker.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.manutd.tracker.R
import com.manutd.tracker.data.BarcelonaFeed
import com.manutd.tracker.data.ClubRepository
import com.manutd.tracker.data.CrestResolver
import com.manutd.tracker.data.DemoPhase
import com.manutd.tracker.data.MatchStateMachine
import com.manutd.tracker.data.NewsTickerItem
import com.manutd.tracker.data.TransferWindowDemo
import com.manutd.tracker.data.WidgetMode
import com.manutd.tracker.data.WidgetPrefs
import com.manutd.tracker.data.WidgetSettings
import com.manutd.tracker.data.WidgetTint
import com.manutd.tracker.widget.BarcelonaWidgetUpdater
import com.manutd.tracker.widget.CompactBarWidgetProvider
import com.manutd.tracker.widget.FormRankWidgetProvider
import com.manutd.tracker.widget.MatchCardWidgetProvider
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun WidgetLabScreen(
    feed: BarcelonaFeed,
    nowMillis: Long,
    onFeedReloaded: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var settings by remember { mutableStateOf(WidgetPrefs.loadWidgetSettings(context)) }
    var previewMode by remember { mutableIntStateOf(0) } // 0 = 2x2 Season Hub, 1 = 4x2 Match Card
    var tickerIdx by remember { mutableIntStateOf(0) }
    var syncLabel by remember { mutableStateOf(WidgetPrefs.getLastSyncLabel(context)) }
    var isSyncing by remember { mutableStateOf(false) }
    var isCheckingUpdate by remember { mutableStateOf(false) }
    var updateResult by remember { mutableStateOf<ClubRepository.ReleaseInfo?>(null) }
    var updateMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(feed.newsTicker.size) {
        if (feed.newsTicker.isEmpty()) return@LaunchedEffect
        while (true) {
            delay(4200L)
            tickerIdx = (tickerIdx + 1) % feed.newsTicker.size
        }
    }

    fun updateSettings(next: WidgetSettings) {
        settings = next
        WidgetPrefs.saveWidgetSettings(context, next)
        BarcelonaWidgetUpdater.updateAll(context)
    }

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            updateSettings(settings.copy(tier1Notifications = true))
            Toast.makeText(context, "Tier 1 alerts enabled", Toast.LENGTH_SHORT).show()
        } else {
            updateSettings(settings.copy(tier1Notifications = false))
            Toast.makeText(context, "Notification permission denied", Toast.LENGTH_SHORT).show()
        }
    }

    val state = MatchStateMachine.resolveWidgetState(feed.fixtures, nowMillis, settings.demoPhase)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(UtdColors.Bg)
            .padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { Spacer(Modifier.height(6.dp)) }

        // Live In-App Stadium Frosted-Glass Preview (2x2 Season Hub or 4x2 Match Card)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "LIVE WIDGET PREVIEW",
                    color = UtdColors.TextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = previewMode == 0,
                        onClick = { previewMode = 0 },
                        label = { Text("2×2 Hub", fontSize = 10.sp, fontWeight = FontWeight.Bold) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = UtdColors.Blue,
                            selectedLabelColor = Color.White,
                            containerColor = UtdColors.CardElevated,
                            labelColor = UtdColors.TextMuted
                        )
                    )
                    FilterChip(
                        selected = previewMode == 1,
                        onClick = { previewMode = 1 },
                        label = { Text("4×2 Card", fontSize = 10.sp, fontWeight = FontWeight.Bold) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = UtdColors.Blue,
                            selectedLabelColor = Color.White,
                            containerColor = UtdColors.CardElevated,
                            labelColor = UtdColors.TextMuted
                        )
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF1D4ED8), Color(0xFF6D28D9), Color(0xFFBE123C), Color(0xFF0F172A))
                        )
                    )
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                val activeNews = if (feed.newsTicker.isNotEmpty()) feed.newsTicker[tickerIdx % feed.newsTicker.size] else null
                if (previewMode == 0) {
                    LiveSeasonHubPreview(
                        feed = feed,
                        stateMode = state?.mode ?: WidgetMode.COUNTDOWN,
                        statusText = state?.statusText ?: "NEXT",
                        fixture = state?.fixture,
                        nowMillis = nowMillis,
                        settings = settings,
                        activeNews = activeNews,
                        onNewsClick = { url ->
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                        }
                    )
                } else {
                    LiveGlassWidgetPreview(
                        feed = feed,
                        stateMode = state?.mode ?: WidgetMode.COUNTDOWN,
                        statusText = state?.statusText ?: "NEXT",
                        fixture = state?.fixture,
                        nextTransitionMillis = state?.nextTransitionMillis ?: nowMillis,
                        liveMinute = state?.liveMinute,
                        nowMillis = nowMillis,
                        settings = settings,
                        activeNews = activeNews,
                        onNewsClick = { url ->
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                        }
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Every control below saves instantly and pushes live to your home-screen widgets. Tap the ticker above to test opening its news source.",
                color = UtdColors.TextMuted,
                fontSize = 11.sp
            )
        }

        // Glass Opacity & Tint Controls
        item {
            CardBox {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Glass Opacity", color = UtdColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text("${settings.opacityPercent}%", color = UtdColors.Gold, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace)
                }
                Slider(
                    value = settings.opacityPercent.toFloat(),
                    onValueChange = { updateSettings(settings.copy(opacityPercent = it.toInt().coerceIn(20, 85))) },
                    valueRange = 20f..85f,
                    colors = SliderDefaults.colors(
                        thumbColor = UtdColors.Gold,
                        activeTrackColor = UtdColors.BlueBright,
                        inactiveTrackColor = UtdColors.CardElevated
                    )
                )
                Spacer(Modifier.height(6.dp))
                Text("Glass Tint", color = UtdColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    WidgetTint.values().forEach { tint ->
                        FilterChip(
                            selected = settings.tint == tint,
                            onClick = { updateSettings(settings.copy(tint = tint)) },
                            label = { Text(tint.label, fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = UtdColors.Blue,
                                selectedLabelColor = Color.White,
                                containerColor = UtdColors.CardElevated,
                                labelColor = UtdColors.TextMuted
                            )
                        )
                    }
                }
            }
        }

        // Lifecycle Phase Simulator
        item {
            CardBox {
                Text("Lifecycle Phase Tester", color = UtdColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(
                    text = "Preview how widgets behave before kickoff, during LIVE play, in the 24h post-match hold, and after rollover.",
                    color = UtdColors.TextMuted,
                    fontSize = 11.sp
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DemoPhase.values().forEach { phase ->
                        FilterChip(
                            selected = settings.demoPhase == phase,
                            onClick = { updateSettings(settings.copy(demoPhase = phase)) },
                            label = { Text(phase.label, fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = UtdColors.Garnet,
                                selectedLabelColor = Color.White,
                                containerColor = UtdColors.CardElevated,
                                labelColor = UtdColors.TextMuted
                            )
                        )
                    }
                }
            }
        }

        // Display Toggles
        item {
            CardBox {
                Text("Display Options", color = UtdColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Spacer(Modifier.height(6.dp))
                SettingToggleRow(
                    title = "Old Trafford Stadium Backdrop",
                    subtitle = "Blend night stadium artwork behind the glass",
                    checked = settings.showStadiumBg
                ) { updateSettings(settings.copy(showStadiumBg = it)) }
                SettingToggleRow(
                    title = "News & Transfer Ticker",
                    subtitle = "Left-to-right clickable news & signings scroll",
                    checked = settings.showNewsTicker
                ) { updateSettings(settings.copy(showNewsTicker = it)) }
                SettingToggleRow(
                    title = "Morning Spoiler Blur",
                    subtitle = "Hide FT/LIVE scores as '? – ?' until opened",
                    checked = settings.spoilerBlur
                ) { updateSettings(settings.copy(spoilerBlur = it)) }
                SettingToggleRow(
                    title = "Show Stadium / Venue",
                    subtitle = "Display venue name on the 4×2 widget",
                    checked = settings.showVenue
                ) { updateSettings(settings.copy(showVenue = it)) }
                SettingToggleRow(
                    title = "Show FT Scorers",
                    subtitle = "Display goalscorers during the 24h hold",
                    checked = settings.showScorers
                ) { updateSettings(settings.copy(showScorers = it)) }
                SettingToggleRow(
                    title = "Compact Countdown",
                    subtitle = "Format as '5d 23h' instead of '5d 23h 14m'",
                    checked = settings.compactCountdown
                ) { updateSettings(settings.copy(compactCountdown = it)) }
                SettingToggleRow(
                    title = "Tier 1 Transfer Alerts (Optional)",
                    subtitle = "Notify when Romano, Ornstein or beat writers break news",
                    checked = settings.tier1Notifications
                ) { enable ->
                    if (enable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                            PackageManager.PERMISSION_GRANTED
                        if (granted) updateSettings(settings.copy(tier1Notifications = true))
                        else notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        updateSettings(settings.copy(tier1Notifications = enable))
                    }
                }
                SettingToggleRow(
                    title = "Match Alert: Kickoff",
                    subtitle = "Notify when match kicks off (respects Spoiler Blur)",
                    checked = settings.matchAlertsKickoff
                ) { enable ->
                    if (enable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    updateSettings(settings.copy(matchAlertsKickoff = enable))
                }
                SettingToggleRow(
                    title = "Match Alert: Goals",
                    subtitle = "Notify on live goals scored",
                    checked = settings.matchAlertsGoals
                ) { enable ->
                    if (enable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    updateSettings(settings.copy(matchAlertsGoals = enable))
                }
                SettingToggleRow(
                    title = "Match Alert: Red Cards",
                    subtitle = "Notify on sendings-off",
                    checked = settings.matchAlertsCards
                ) { enable ->
                    if (enable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    updateSettings(settings.copy(matchAlertsCards = enable))
                }
                SettingToggleRow(
                    title = "Match Alert: HT / FT",
                    subtitle = "Notify at halftime & full time",
                    checked = settings.matchAlertsHalfFull
                ) { enable ->
                    if (enable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    updateSettings(settings.copy(matchAlertsHalfFull = enable))
                }
                SettingToggleRow(
                    title = "Transfer Window Countdown",
                    subtitle = "Auto-shows 100h before open, final 100h & hides when closed",
                    checked = settings.showTransferWindow
                ) { updateSettings(settings.copy(showTransferWindow = it)) }
                SettingToggleRow(
                    title = "Tier 1 Transfers Only (Off-Window)",
                    subtitle = "When window closes, keep only Tier 1 journalist transfer rumours",
                    checked = settings.tier1OnlyWhenClosed
                ) { updateSettings(settings.copy(tier1OnlyWhenClosed = it)) }
                Spacer(Modifier.height(6.dp))
                Text("Transfer Window Preview", color = UtdColors.TextMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TransferWindowDemo.values().forEach { mode ->
                        FilterChip(
                            selected = settings.transferWindowDemo == mode,
                            onClick = { updateSettings(settings.copy(transferWindowDemo = mode)) },
                            label = { Text(mode.label, fontSize = 10.5.sp, fontWeight = FontWeight.Bold) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = UtdColors.Gold,
                                selectedLabelColor = Color(0xFF0F172A),
                                containerColor = UtdColors.CardElevated,
                                labelColor = UtdColors.TextMuted
                            )
                        )
                    }
                }
            }
        }

        // 1-Tap Pin to Home Screen
        item {
            CardBox {
                Text("Add Widgets to Home Screen", color = UtdColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(
                    text = "Tap to request pinning directly, or long-press your home screen → Widgets → Man Utd FC.",
                    color = UtdColors.TextMuted,
                    fontSize = 11.sp
                )
                Spacer(Modifier.height(10.dp))
                PinButton("Pin 2×2 Season Hub", "Top-right crest, UCL/FA Cup/EFL Cup, news & transfer scroll") {
                    val ok = BarcelonaWidgetUpdater.requestPin(context, FormRankWidgetProvider::class.java)
                    if (!ok) Toast.makeText(context, "Long-press home screen → Widgets → Man Utd FC", Toast.LENGTH_LONG).show()
                }
                Spacer(Modifier.height(8.dp))
                PinButton("Pin 4×2 Match Card", "Dual crests, Old Trafford glass, cup strip & clickable ticker") {
                    val ok = BarcelonaWidgetUpdater.requestPin(context, MatchCardWidgetProvider::class.java)
                    if (!ok) Toast.makeText(context, "Long-press home screen → Widgets → Man Utd FC", Toast.LENGTH_LONG).show()
                }
                Spacer(Modifier.height(8.dp))
                PinButton("Pin 4×1 Compact Bar", "Sleek single-row ticker with Old Trafford backdrop") {
                    val ok = BarcelonaWidgetUpdater.requestPin(context, CompactBarWidgetProvider::class.java)
                    if (!ok) Toast.makeText(context, "Long-press home screen → Widgets → Man Utd FC", Toast.LENGTH_LONG).show()
                }
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        val err = BarcelonaWidgetUpdater.updateAll(context)
                        val msg = if (err == null) "All widgets refreshed" else "Refresh issue: $err"
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(1.dp, UtdColors.BlueBright)
                ) {
                    Text("Force Refresh All Widgets", color = UtdColors.BlueBright, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Remote Feed Sync & App Updates
        item {
            CardBox {
                Text("Live Feed & Updates", color = UtdColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Spacer(Modifier.height(4.dp))
                Text("Status: $syncLabel", color = UtdColors.TextMuted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            if (isSyncing) return@Button
                            isSyncing = true
                            scope.launch {
                                val res = ClubRepository.refreshFromRemote(context)
                                val liveOk = runCatching { com.manutd.tracker.data.LiveMatchClient.refreshAll(context, force = true) }.getOrDefault(false)
                                isSyncing = false
                                if (res.isSuccess || liveOk) {
                                    syncLabel = res.getOrNull() ?: "Live ESPN synced"
                                    BarcelonaWidgetUpdater.updateAll(context)
                                    onFeedReloaded()
                                    Toast.makeText(context, "Live match, table, news & widgets synced", Toast.LENGTH_SHORT).show()
                                } else {
                                    Toast.makeText(context, "Sync failed: ${res.exceptionOrNull()?.localizedMessage ?: "No connection"}", Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = UtdColors.Blue)
                    ) {
                        if (isSyncing) {
                            CircularProgressIndicator(Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                        } else {
                            Text("Sync Feed", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            if (isCheckingUpdate) return@OutlinedButton
                            isCheckingUpdate = true
                            updateMsg = null
                            scope.launch {
                                val res = ClubRepository.checkLatestRelease()
                                isCheckingUpdate = false
                                res.onSuccess { info ->
                                    updateResult = info
                                    updateMsg = "Latest GitHub release: ${info.tag}"
                                }.onFailure { err ->
                                    updateMsg = "Check failed: ${err.localizedMessage}"
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                        border = BorderStroke(1.dp, UtdColors.Border)
                    ) {
                        if (isCheckingUpdate) {
                            CircularProgressIndicator(Modifier.size(16.dp), color = UtdColors.Gold, strokeWidth = 2.dp)
                        } else {
                            Text("Check Updates", color = UtdColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
                if (updateMsg != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(updateMsg!!, color = UtdColors.Gold, fontSize = 11.sp)
                    updateResult?.let { info ->
                        Spacer(Modifier.height(6.dp))
                        Button(
                            onClick = {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(info.apkUrl))
                                context.startActivity(intent)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = UtdColors.WinGreen),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Download APK (${info.tag})", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(18.dp)) }
    }
}

@Composable
private fun glassOverlayBrush(settings: WidgetSettings): Brush {
    val alpha = (settings.opacityPercent.coerceIn(20, 85) / 100f)
    val a = if (settings.showStadiumBg) (alpha * 0.85f).coerceIn(0.22f, 0.86f) else alpha
    return when (settings.tint) {
        WidgetTint.MINIMAL -> Brush.linearGradient(
            listOf(Color(0xFF140E12).copy(alpha = a), Color(0xFF1E0E12).copy(alpha = a))
        )
        WidgetTint.RED_DEVILS -> Brush.linearGradient(
            listOf(Color(0xFFA81616).copy(alpha = a), Color(0xFF120A0E).copy(alpha = a))
        )
        WidgetTint.MIDNIGHT -> Brush.linearGradient(
            listOf(Color(0xFF070B16).copy(alpha = (a + 0.08f).coerceAtMost(0.90f)), Color(0xFF0E1220).copy(alpha = (a + 0.08f).coerceAtMost(0.90f)))
        )
        WidgetTint.LIGHT_FROST -> Brush.linearGradient(
            listOf(Color(0xFFF8FAFC).copy(alpha = (a + 0.08f).coerceAtMost(0.90f)), Color(0xFFE8F0F8).copy(alpha = a))
        )
    }
}

@Composable
private fun AnimatedNewsTickerBar(
    item: NewsTickerItem?,
    light: Boolean,
    onNewsClick: (String) -> Unit
) {
    if (item == null) return
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onNewsClick(item.url) },
        shape = RoundedCornerShape(9.dp),
        color = Color(0x66060B16),
        border = BorderStroke(0.8.dp, UtdColors.Gold.copy(alpha = 0.35f))
    ) {
        AnimatedContent(
            targetState = item,
            transitionSpec = {
                (slideInHorizontally { -it } + fadeIn()) togetherWith (slideOutHorizontally { it } + fadeOut())
            },
            label = "news_ticker"
        ) { current ->
            val isTransfer = current.tag.equals("TRANSFER", ignoreCase = true)
            val txtColor = when {
                isTransfer && light -> Color(0xFF92400E)
                isTransfer -> UtdColors.Gold
                light -> Color(0xFF0F172A)
                else -> Color(0xFFF8FAFC)
            }
            Text(
                text = "${if (isTransfer) "🔁 TRANSFER" else current.tag} · ${current.headline} · ${current.source} ›",
                color = txtColor,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
            )
        }
    }
}

@Composable
private fun LiveSeasonHubPreview(
    feed: BarcelonaFeed,
    stateMode: WidgetMode,
    statusText: String,
    fixture: com.manutd.tracker.data.FixtureItem?,
    nowMillis: Long,
    settings: WidgetSettings,
    activeNews: NewsTickerItem?,
    onNewsClick: (String) -> Unit
) {
    val light = settings.tint == WidgetTint.LIGHT_FROST
    val primaryText = if (light) Color(0xFF0F172A) else Color.White
    val secondaryText = if (light) Color(0xFF334155) else Color(0xFFE2E8F0)
    val accentGold = if (light) Color(0xFFB45309) else Color(0xFFFDE047)

    Box(
        modifier = Modifier
            .width(230.dp)
            .clip(RoundedCornerShape(24.dp))
            .border(1.2.dp, Color.White.copy(alpha = if (light) 0.65f else 0.45f), RoundedCornerShape(24.dp))
    ) {
        if (settings.showStadiumBg) {
            Image(
                painter = painterResource(R.drawable.stadium_bg_tall),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize().alpha(if (light) 0.35f else 0.85f)
            )
        }
        Box(modifier = Modifier.matchParentSize().background(glassOverlayBrush(settings)))
        Column(modifier = Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text("#${feed.leaguePos} PREMIER LG", color = primaryText, fontWeight = FontWeight.Black, fontSize = 15.sp)
                    Text("${feed.leaguePts} pts (${feed.leagueGap})", color = accentGold, fontWeight = FontWeight.Bold, fontSize = 11.5.sp)
                }
                Image(
                    painter = painterResource(R.drawable.crest_man_utd),
                    contentDescription = "Manchester United",
                    modifier = Modifier.size(30.dp),
                    contentScale = ContentScale.Fit
                )
            }
            Surface(
                shape = RoundedCornerShape(99.dp),
                color = Color.Black.copy(alpha = 0.28f),
                border = BorderStroke(0.6.dp, Color.White.copy(alpha = 0.25f))
            ) {
                val formAnnotated = buildAnnotatedString {
                    withStyle(SpanStyle(color = if (light) Color(0xFF334155) else Color(0xFFE2E8F0))) {
                        append("${feed.streakText} · ")
                    }
                    feed.leagueForm.forEachIndexed { idx, code ->
                        val c = when (code.uppercase()) {
                            "W" -> if (light) Color(0xFF047857) else Color(0xFF4ADE80)
                            "L" -> if (light) Color(0xFFB91C1C) else Color(0xFFF87171)
                            else -> if (light) Color(0xFF475569) else Color(0xFFCBD5E1)
                        }
                        withStyle(SpanStyle(color = c)) { append(code.uppercase()) }
                        if (idx < feed.leagueForm.lastIndex) append(" ")
                    }
                }
                Text(
                    text = formAnnotated,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
            CupStatusPill("UCL", feed.uclWidgetText, Color(0xFF60A5FA), primaryText)
            CupStatusPill("FA CUP", feed.cup1Status, Color(0xFF34D399), primaryText)
            CupStatusPill("EFL", feed.cup2Status, Color(0xFFFB7185), primaryText)
            val nextTxt = fixture?.let {
                when (stateMode) {
                    WidgetMode.COUNTDOWN -> "Next: ${CrestResolver.compactName(it.home)} vs ${CrestResolver.compactName(it.away)} · ${MatchStateMachine.formatCountdown(it.kickoffMillis - nowMillis, true)}"
                    WidgetMode.LIVE -> "$statusText · ${CrestResolver.compactName(it.home)} vs ${CrestResolver.compactName(it.away)}"
                    WidgetMode.RESULT_HOLD -> if (settings.spoilerBlur) "FT · Hidden" else "FT ${it.scoreText} · ${CrestResolver.compactName(it.away)}"
                }
            } ?: "Tap to open"
            Text(nextTxt, color = secondaryText, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (settings.showNewsTicker) {
                AnimatedNewsTickerBar(activeNews, light, onNewsClick)
            }
        }
    }
}

@Composable
private fun CupStatusPill(label: String, value: String, accent: Color, valueColor: Color) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(9.dp),
        color = Color(0x40000000),
        border = BorderStroke(0.6.dp, Color.White.copy(alpha = 0.2f))
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, color = accent, fontSize = 9.sp, fontWeight = FontWeight.Black)
            Text(value, color = valueColor, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun LiveGlassWidgetPreview(
    feed: BarcelonaFeed,
    stateMode: WidgetMode,
    statusText: String,
    fixture: com.manutd.tracker.data.FixtureItem?,
    nextTransitionMillis: Long,
    liveMinute: Int?,
    nowMillis: Long,
    settings: WidgetSettings,
    activeNews: NewsTickerItem?,
    onNewsClick: (String) -> Unit
) {
    val light = settings.tint == WidgetTint.LIGHT_FROST
    val primaryText = if (light) Color(0xFF0F172A) else Color.White
    val secondaryText = if (light) Color(0xFF334155) else Color(0xFFE2E8F0)
    val accentGold = if (light) Color(0xFFB45309) else Color(0xFFFDE047)
    val winGreen = if (light) Color(0xFF047857) else Color(0xFF6EE7B7)
    val liveRed = if (light) Color(0xFFB91C1C) else Color(0xFFFCA5A5)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .border(1.2.dp, Color.White.copy(alpha = if (light) 0.65f else 0.42f), RoundedCornerShape(22.dp))
    ) {
        if (settings.showStadiumBg) {
            Image(
                painter = painterResource(R.drawable.stadium_bg_wide),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize().alpha(if (light) 0.35f else 0.85f)
            )
        }
        Box(modifier = Modifier.matchParentSize().background(glassOverlayBrush(settings)))
        Column(modifier = Modifier.padding(14.dp)) {
            if (fixture == null) {
                Text("MAN UTD FC", color = primaryText, fontWeight = FontWeight.Black)
                return@Column
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(fixture.comp.uppercase(), color = primaryText, fontSize = 10.sp, fontWeight = FontWeight.Black)
                Text(
                    text = "${if (feed.uclPhase.equals("LEAGUE", true)) "UCL #${feed.uclPos}" else "UCL ${feed.uclWidgetText}"} · FA ${feed.cup1Status.substringBefore(" ·")}",
                    color = secondaryText,
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 6.dp).weight(1f)
                )
                Surface(shape = RoundedCornerShape(99.dp), color = Color.Black.copy(alpha = if (light) 0.12f else 0.38f)) {
                    val pillText = if (settings.spoilerBlur && stateMode == WidgetMode.RESULT_HOLD) "FT · HIDDEN" else statusText
                    val outcomeCol = when (fixture.clubOutcome) {
                        "WIN" -> winGreen
                        "LOSS" -> liveRed
                        "DRAW" -> if (light) Color(0xFF475569) else Color(0xFFCBD5E1)
                        else -> primaryText
                    }
                    val pillColor = when {
                        stateMode == WidgetMode.LIVE -> liveRed
                        stateMode == WidgetMode.RESULT_HOLD && !settings.spoilerBlur -> outcomeCol
                        else -> accentGold
                    }
                    Text(pillText, color = pillColor, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                TeamPreviewBadge(fixture.home, primaryText, light, Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1.3f)) {
                    when (stateMode) {
                        WidgetMode.COUNTDOWN -> {
                            Text("KICKOFF IN", color = secondaryText, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                            Text(
                                text = MatchStateMachine.formatCountdown((fixture.kickoffMillis - nowMillis).coerceAtLeast(0L), settings.compactCountdown),
                                color = primaryText,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        WidgetMode.LIVE -> {
                            Text("LIVE MATCH", color = liveRed, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                            Text(if (settings.spoilerBlur) "? – ?" else fixture.scoreText, color = primaryText, fontSize = 23.sp, fontWeight = FontWeight.Black)
                            Spacer(Modifier.height(3.dp))
                            LinearProgressIndicator(
                                progress = { ((liveMinute ?: 45).coerceIn(1, 90) / 90f) },
                                modifier = Modifier.width(84.dp).height(5.dp).clip(RoundedCornerShape(4.dp)),
                                color = liveRed,
                                trackColor = Color.White.copy(alpha = 0.2f)
                            )
                        }
                        WidgetMode.RESULT_HOLD -> {
                            val hrs = ((nextTransitionMillis - nowMillis) / 3_600_000L).coerceAtLeast(1L)
                            Text("NEXT IN ~${hrs}H", color = secondaryText, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                            val scoreCol = when (fixture.clubOutcome) {
                                "WIN" -> winGreen
                                "LOSS" -> liveRed
                                "DRAW" -> if (light) Color(0xFF475569) else Color(0xFFCBD5E1)
                                else -> primaryText
                            }
                            Text(if (settings.spoilerBlur) "? – ?" else fixture.scoreText, color = if (settings.spoilerBlur) primaryText else scoreCol, fontSize = 23.sp, fontWeight = FontWeight.Black)
                            if (settings.showScorers && !settings.spoilerBlur && !fixture.scorers.isNullOrBlank()) {
                                Text("⚽ ${fixture.scorers}", color = secondaryText, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    Text(MatchStateMachine.formatIstKickoff(fixture.kickoffMillis, fixture.timeTbc), color = accentGold, fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold)
                    if (settings.showVenue && fixture.venue.isNotBlank()) {
                        Text(fixture.venue, color = secondaryText, fontSize = 8.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                TeamPreviewBadge(fixture.away, primaryText, light, Modifier.weight(1f))
            }
            if (settings.showNewsTicker) {
                Spacer(Modifier.height(8.dp))
                AnimatedNewsTickerBar(activeNews, light, onNewsClick)
            }
        }
    }
}

@Composable
private fun TeamPreviewBadge(team: String, textColor: Color, light: Boolean, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = if (light) 0.7f else 0.16f))
                .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(CrestResolver.resForTeam(team)),
                contentDescription = team,
                modifier = Modifier.size(30.dp),
                contentScale = ContentScale.Fit
            )
        }
        Spacer(Modifier.height(3.dp))
        Text(
            text = CrestResolver.shortName(team),
            color = textColor,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Black,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SettingToggleRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, color = UtdColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            Text(subtitle, color = UtdColors.TextMuted, fontSize = 10.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = UtdColors.BlueBright,
                uncheckedThumbColor = UtdColors.TextMuted,
                uncheckedTrackColor = UtdColors.CardElevated
            )
        )
    }
}

@Composable
private fun PinButton(title: String, subtitle: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = UtdColors.CardElevated,
        border = BorderStroke(1.dp, UtdColors.Border)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = UtdColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text(subtitle, color = UtdColors.TextMuted, fontSize = 10.sp)
            }
            Surface(shape = RoundedCornerShape(99.dp), color = UtdColors.Blue) {
                Text("PIN", color = Color.White, fontWeight = FontWeight.Black, fontSize = 10.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
            }
        }
    }
}
